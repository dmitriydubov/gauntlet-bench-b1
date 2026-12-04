package com.example.checkout.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The HTTP API end to end: the real application on a random port, plain JSON over HTTP.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiTest {

    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Value("${local.server.port}")
    private int port;

    @Test
    void aProductIsCreatedAndRead() throws Exception {
        String sku = sku();
        Reply created = post("/api/products", "{\"sku\":\"" + sku + "\",\"name\":\"Tea\",\"price\":\"120.5\"}");
        assertEquals(201, created.status());
        assertEquals("120.50", created.json().get("price").asString());
        assertFalse(created.json().get("promotional").asBoolean());

        Reply read = get("/api/products/" + sku);
        assertEquals(200, read.status());
        assertEquals("Tea", read.json().get("name").asString());
    }

    @Test
    void refusalsCarryTheirCode() throws Exception {
        String sku = sku();
        assertError(post("/api/products", "{\"sku\":\"bad sku\",\"name\":\"Tea\",\"price\":\"1\"}"), 400, "VALIDATION");
        assertError(post("/api/products", "{\"sku\":\"" + sku + "\",\"name\":\"Tea\",\"price\":\"0\"}"), 400, "VALIDATION");
        assertError(post("/api/products", "not json"), 400, "VALIDATION");
        assertEquals(201, post("/api/products", product(sku, "1", false)).status());
        assertError(post("/api/products", product(sku, "1", false)), 409, "DUPLICATE_SKU");
        assertError(get("/api/products/NONE-" + sku), 404, "NOT_FOUND");
        assertError(get("/api/carts/none"), 404, "NOT_FOUND");
        assertError(get("/api/orders/none"), 404, "NOT_FOUND");
    }

    @Test
    void aCartIsFilledAndOrdered() throws Exception {
        String tea = sku();
        String cup = sku();
        post("/api/products", product(tea, "120.50", false));
        post("/api/products", product(cup, "300", true));

        Reply cart = post("/api/carts", "");
        assertEquals(201, cart.status());
        String cartId = cart.json().get("id").asString();
        assertEquals("0.00", cart.json().get("subtotal").asString());

        post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + tea + "\",\"quantity\":2}");
        Reply filled = post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + cup + "\",\"quantity\":1}");
        assertEquals(200, filled.status());
        assertEquals("541.00", filled.json().get("subtotal").asString());
        JsonNode line = filled.json().get("items").get(1);
        assertEquals(cup, line.get("sku").asString());
        assertTrue(line.get("promotional").asBoolean());
        assertEquals("300.00", line.get("total").asString());

        Reply order = post("/api/orders", "{\"cartId\":\"" + cartId + "\"}");
        assertEquals(201, order.status());
        assertEquals("541.00", order.json().get("subtotal").asString());
        assertTrue(order.json().has("promoCode") && order.json().get("promoCode").isNull(), order.body());
        assertEquals("0.00", order.json().get("discount").asString());
        assertEquals("541.00", order.json().get("total").asString());
        assertEquals(2, order.json().get("items").size());
        Instant.parse(order.json().get("createdAt").asString());

        Reply again = get("/api/orders/" + order.json().get("id").asString());
        assertEquals(cartId, again.json().get("cartId").asString());
        assertTrue(again.json().has("promoCode") && again.json().get("promoCode").isNull(), again.body());
        assertEquals("0.00", again.json().get("discount").asString());
    }

    @Test
    void requestsWithoutTheirFieldsAreRefused() throws Exception {
        String cartId = post("/api/carts", "").json().get("id").asString();
        assertError(post("/api/carts/" + cartId + "/items", "{\"sku\":\"X\"}"), 400, "VALIDATION");
        assertError(post("/api/carts/" + cartId + "/items", "{\"sku\":\"NONE\",\"quantity\":1}"), 404, "NOT_FOUND");
        assertError(post("/api/orders", "{}"), 400, "VALIDATION");
        assertError(post("/api/orders", "{\"cartId\":\"   \"}"), 400, "VALIDATION");
        assertError(post("/api/orders", "{\"cartId\":\"" + cartId + "\"}"), 422, "EMPTY_CART");
    }

    @Test
    void promoCodeApiRejectsWrongJsonTypesAcceptsExplicitNullAndFormatsNotFoundDetail() throws Exception {
        String base = "\"code\":\"TYPE10\",\"type\":\"PERCENT\",\"value\":\"10\",\"validFrom\":\"2027-06-01\","
                + "\"validTo\":\"2027-08-31\",\"usageLimit\":10";
        String[] badPayloads = {
                "{" + base.replace("\"usageLimit\":10", "\"usageLimit\":1.9") + "}",
                "{" + base.replace("\"usageLimit\":10", "\"usageLimit\":\"10\"") + "}",
                "{" + base.replace("\"usageLimit\":10", "\"usageLimit\":\"\"") + "}",
                "{" + base.replace("\"usageLimit\":10", "\"usageLimit\":true") + "}",
                "{" + base + ",\"active\":\"\"}",
                "{" + base + ",\"active\":\"null\"}",
                "{" + base + ",\"active\":\"false\"}",
                "{" + base + ",\"active\":0}",
                "{" + base + ",\"active\":1}",
                "{" + base.replace("\"value\":\"10\"", "\"value\":10") + "}",
                "{" + base + ",\"minOrderAmount\":1000}",
                "{" + base.replace("\"code\":\"TYPE10\"", "\"code\":1234") + "}"
        };
        for (String payload : badPayloads) {
            Reply reply = post("/api/promo-codes", payload);
            assertError(reply, 400, "VALIDATION");
            assertEquals("body", reply.json().get("detail").asString(), reply.body());
        }

        Reply created = post("/api/promo-codes",
                "{" + base + ",\"minOrderAmount\":null,\"active\":null}");
        assertEquals(201, created.status(), created.body());
        assertEquals("0.00", created.json().get("minOrderAmount").asString());
        assertTrue(created.json().get("active").asBoolean());

        Reply missing = get("/api/promo-codes/MISSING10");
        assertError(missing, 404, "NOT_FOUND");
        assertEquals("promo-code MISSING10", missing.json().get("detail").asString());
    }

    @Test
    void cartPromoEndpointsSerializeNullFieldsAndRejectNonStringCode() throws Exception {
        String tea = sku();
        String code = "API" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        assertEquals(201, post("/api/products", product(tea, "1000.00", false)).status());
        assertEquals(201, post("/api/promo-codes", "{\"code\":\"" + code
                + "\",\"type\":\"PERCENT\",\"value\":\"10\",\"validFrom\":\"2020-01-01\",\"validTo\":\"2099-12-31\","
                + "\"usageLimit\":10}").status());

        Reply created = post("/api/carts", "");
        assertEquals(201, created.status());
        assertTrue(created.json().has("promo") && created.json().get("promo").isNull(), created.body());
        assertEquals("0.00", created.json().get("eligibleSubtotal").asString());
        assertEquals("0.00", created.json().get("discount").asString());
        assertEquals("0.00", created.json().get("total").asString());
        String cartId = created.json().get("id").asString();
        assertEquals(200, post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + tea + "\",\"quantity\":1}").status());

        for (String badBody : new String[]{"", "{\"code\":123}", "{\"code\":true}"}) {
            Reply bad = post("/api/carts/" + cartId + "/promo-code", badBody);
            assertError(bad, 400, "VALIDATION");
            assertEquals("body", bad.json().get("detail").asString(), bad.body());
        }
        Reply missingCode = post("/api/carts/" + cartId + "/promo-code", "{}");
        assertError(missingCode, 400, "VALIDATION");
        assertEquals("code", missingCode.json().get("detail").asString());

        Reply applied = post("/api/carts/" + cartId + "/promo-code", "{\"code\":\" " + code.toLowerCase() + " \"}");
        assertEquals(200, applied.status(), applied.body());
        JsonNode promo = applied.json().get("promo");
        assertEquals(code, promo.get("code").asString());
        assertTrue(promo.get("applicable").asBoolean());
        assertTrue(promo.has("reason") && promo.get("reason").isNull(), applied.body());
        assertEquals("100.00", applied.json().get("discount").asString());
        assertEquals("900.00", applied.json().get("total").asString());

        Reply removed = delete("/api/carts/" + cartId + "/promo-code");
        assertEquals(200, removed.status(), removed.body());
        assertTrue(removed.json().has("promo") && removed.json().get("promo").isNull(), removed.body());
        assertEquals("0.00", removed.json().get("discount").asString());
        assertEquals("1000.00", removed.json().get("total").asString());
    }

    @Test
    void cartPromoEndpointsHandleMixedCartGetAndRefusals() throws Exception {
        String tea = sku();
        String cup = sku();
        String code = "MIX" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        assertEquals(201, post("/api/products", product(tea, "1000.00", false)).status());
        assertEquals(201, post("/api/products", product(cup, "500.00", true)).status());
        assertEquals(201, post("/api/promo-codes", "{\"code\":\"" + code
                + "\",\"type\":\"PERCENT\",\"value\":\"10\",\"validFrom\":\"2020-01-01\",\"validTo\":\"2099-12-31\","
                + "\"usageLimit\":10,\"minOrderAmount\":\"1000.00\"}").status());

        String cartId = post("/api/carts", "").json().get("id").asString();
        assertEquals(200, post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + tea + "\",\"quantity\":1}").status());
        assertEquals(200, post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + cup + "\",\"quantity\":1}").status());

        Reply beforePromo = get("/api/carts/" + cartId);
        assertEquals(200, beforePromo.status(), beforePromo.body());
        assertEquals("1500.00", beforePromo.json().get("subtotal").asString());
        assertEquals("1000.00", beforePromo.json().get("eligibleSubtotal").asString());
        assertTrue(beforePromo.json().has("promo") && beforePromo.json().get("promo").isNull(), beforePromo.body());
        assertEquals("0.00", beforePromo.json().get("discount").asString());
        assertEquals("1500.00", beforePromo.json().get("total").asString());

        Reply applied = post("/api/carts/" + cartId + "/promo-code", "{\"code\":\"" + code + "\"}");
        assertEquals(200, applied.status(), applied.body());
        assertEquals("100.00", applied.json().get("discount").asString());
        assertEquals("1400.00", applied.json().get("total").asString());

        Reply refused = post("/api/carts/" + cartId + "/promo-code", "{\"code\":\"MISSING10\"}");
        assertError(refused, 422, "PROMO_NOT_APPLICABLE");
        assertEquals("UNKNOWN_CODE", refused.json().get("detail").asString());
        assertEquals(code, get("/api/carts/" + cartId).json().get("promo").get("code").asString());

        Reply missingApply = post("/api/carts/missing-cart/promo-code", "{\"code\":\"" + code + "\"}");
        assertError(missingApply, 404, "NOT_FOUND");
        assertEquals("cart missing-cart", missingApply.json().get("detail").asString());
        Reply missingDelete = delete("/api/carts/missing-cart/promo-code");
        assertError(missingDelete, 404, "NOT_FOUND");
        assertEquals("cart missing-cart", missingDelete.json().get("detail").asString());
    }

    @Test
    void orderApiEnforcesPromoUsageLimitIdempotencyAndStrictJsonTypes() throws Exception {
        String tea = sku();
        String code = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        assertEquals(201, post("/api/products", product(tea, "1000.00", false)).status());
        assertEquals(201, post("/api/promo-codes", "{\"code\":\"" + code
                + "\",\"type\":\"PERCENT\",\"value\":\"10\",\"validFrom\":\"2020-01-01\",\"validTo\":\"2099-12-31\","
                + "\"usageLimit\":1}").status());
        String cartId = post("/api/carts", "").json().get("id").asString();
        assertEquals(200, post("/api/carts/" + cartId + "/items", "{\"sku\":\"" + tea + "\",\"quantity\":1}").status());
        assertEquals(200, post("/api/carts/" + cartId + "/promo-code", "{\"code\":\"" + code + "\"}").status());

        for (String bad : new String[]{"", "[]", "{\"cartId\":123}", "{\"cartId\":\"" + cartId + "\",\"idempotencyKey\":123}"}) {
            Reply r = post("/api/orders", bad);
            assertError(r, 400, "VALIDATION");
            assertEquals("body", r.json().get("detail").asString(), r.body());
        }
        String key = "key-" + UUID.randomUUID();
        Reply created = post("/api/orders", "{\"cartId\":\"" + cartId + "\",\"idempotencyKey\":\"" + key + "\"}");
        assertEquals(201, created.status(), created.body());
        assertEquals(code, created.json().get("promoCode").asString());
        assertEquals("100.00", created.json().get("discount").asString());
        assertEquals("900.00", created.json().get("total").asString());

        Reply replay = post("/api/orders", "{\"cartId\":\"" + cartId + "\",\"idempotencyKey\":\"" + key + "\"}");
        assertEquals(200, replay.status(), replay.body());
        assertEquals(created.json().get("id").asString(), replay.json().get("id").asString());
        assertEquals(1, get("/api/promo-codes/" + code).json().get("usedCount").asInt());

        Reply conflict = post("/api/orders", "{\"cartId\":\"missing\",\"idempotencyKey\":\"" + key + "\"}");
        assertError(conflict, 409, "IDEMPOTENCY_CONFLICT");
        assertEquals(key, conflict.json().get("detail").asString());

        Reply limitReached = post("/api/orders", "{\"cartId\":\"" + cartId + "\"}");
        assertError(limitReached, 422, "PROMO_NOT_APPLICABLE");
        assertEquals("USAGE_LIMIT_REACHED", limitReached.json().get("detail").asString());
    }

    private static String sku() {
        return "T-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private static String product(String sku, String price, boolean promotional) {
        return "{\"sku\":\"" + sku + "\",\"name\":\"Item\",\"price\":\"" + price + "\",\"promotional\":" + promotional + "}";
    }

    private static void assertError(Reply reply, int status, String code) {
        assertEquals(status, reply.status(), reply.body());
        assertEquals(code, reply.json().get("error").asString(), reply.body());
    }

    private Reply post(String path, String body) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build());
    }

    private Reply get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).GET().build());
    }

    private Reply delete(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)).DELETE().build());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private static Reply send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body());
    }

    private record Reply(int status, String body) {

        JsonNode json() {
            return JSON.readTree(body);
        }
    }
}
