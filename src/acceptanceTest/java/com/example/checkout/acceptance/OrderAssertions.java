package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import tools.jackson.databind.JsonNode;

/**
 * Проверки JSON-ответов заказов и счётчика использований промокодов в приёмочных тестах.
 */
final class OrderAssertions {

    private OrderAssertions() {
    }

    static JsonNode assertOrderAndReread(
            AcceptanceClient client, Reply reply, int expectedStatus,
            String subtotal, String promoCode, String discount, String total) {
        assertEquals(expectedStatus, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertOrderFields(json, subtotal, promoCode, discount, total, reply.body());
        Reply read = client.get("/api/orders/" + json.get("id").asString());
        assertEquals(200, read.status(), read.body());
        assertEquals(json, read.json(), read.body());
        return json;
    }

    static void assertOrderFields(
            JsonNode json, String subtotal, String promoCode, String discount, String total, String context) {
        assertEquals(subtotal, json.get("subtotal").asString(), context);
        assertPromoCodeField(json, promoCode, context);
        assertEquals(discount, json.get("discount").asString(), context);
        assertEquals(total, json.get("total").asString(), context);
    }

    static void assertPromoCodeField(JsonNode json, String expectedPromoCode, String context) {
        JsonNode node = json.get("promoCode");
        if ("null".equals(expectedPromoCode)) {
            assertTrue(json.has("promoCode") && node != null && node.isNull(), context);
            return;
        }
        assertFalse(node == null || node.isNull(), context);
        assertEquals(expectedPromoCode, node.asString(), context);
    }

    static void assertOrderRelation(JsonNode first, JsonNode second, String relation, String context) {
        if ("новый".equals(relation)) {
            assertNotEquals(first.get("id").asString(), second.get("id").asString(), context);
            return;
        }
        if ("тот же".equals(relation)) {
            assertEquals(first, second, context);
            return;
        }
        throw new IllegalArgumentException("Unknown order relation: " + relation);
    }

    static void assertError(Reply reply, int status, String error, String detail) {
        assertEquals(status, reply.status(), reply.body());
        JsonNode json = reply.json();
        assertEquals(error, json.get("error").asString(), reply.body());
        assertEquals(detail, json.get("detail").asString(), reply.body());
    }
}
