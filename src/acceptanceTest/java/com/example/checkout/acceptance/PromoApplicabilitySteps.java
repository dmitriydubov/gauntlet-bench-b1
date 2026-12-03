package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import io.cucumber.java.ru.Дано;
import io.cucumber.java.ru.И;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.JsonNode;

/**
 * Шаги приёмки для проверки применимости промокода к корзине (GET /api/carts/{cartId}/promo-check).
 */
public class PromoApplicabilitySteps {

    private static final ZoneId MOSCOW = ZoneId.of("Europe/Moscow");
    private static final BigDecimal KOPECK = new BigDecimal("0.01");

    private final AcceptanceClient client;
    private final MutableClock clock;
    private String cartId;
    private int skuCounter;
    private Reply lastReply;
    private Reply beforeReply;
    private Reply atReply;
    private Reply afterReply;
    private Reply dayStartReply;
    private Reply dayEndReply;
    private Reply exactAmountReply;
    private Reply belowAmountReply;

    @Autowired
    public PromoApplicabilitySteps(@Value("${local.server.port}") int port, MutableClock clock) {
        this.client = new AcceptanceClient(port);
        this.clock = clock;
    }

    @Дано("текущее время сервиса {string}")
    public void setServiceTime(String isoInstant) {
        clock.set(Instant.parse(isoInstant));
    }

    @Дано("существует промокод {string} с типом {string}, активностью {word}, сроком с {string} по {string} и минимальной суммой {string}")
    public void createPromo(String code, String type, String active, String validFrom, String validTo, String minOrder) {
        String value = "FIXED".equals(type) ? "500" : "10";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("type", type);
        body.put("value", value);
        body.put("validFrom", validFrom);
        body.put("validTo", validTo);
        body.put("usageLimit", 100);
        body.put("minOrderAmount", minOrder);
        body.put("active", AcceptanceClient.parseStrictBoolean(active));
        Reply reply = client.postJson("/api/promo-codes", body);
        assertEquals(201, reply.status(), reply.body());
    }

    @Дано("пустая корзина")
    public void createEmptyCart() {
        cartId = newCart();
    }

    @И("в корзине есть неакционный товар на сумму {string}")
    public void addNonPromotionalItem(String price) {
        if (cartId == null) {
            cartId = newCart();
        }
        addProductToCart(cartId, price, false, 1);
    }

    @Когда("клиент проверяет применимость промокода с пробелами по краям вокруг кода {string}")
    public void checkWithSurroundingSpaces(String code) {
        lastReply = client.get("/api/carts/" + cartId + "/promo-check?code="
                + AcceptanceClient.encodeSegment("  " + code + "  "));
    }

    @Тогда("ответ проверки имеет статус 200 с кодом {string}, применимостью {word} и причиной {string}")
    public void assertCheckWithCode(String code, String applicable, String reason) {
        assertEquals(200, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        assertEquals(code, json.get("code").asString());
        assertApplicableAndReason(json, AcceptanceClient.parseStrictBoolean(applicable), reason);
    }

    @Когда("клиент проверяет промокод {string} за 1 секунду до момента UTC {string}, в момент UTC {string} и через 1 секунду после")
    public void checkAroundUtcBoundary(String code, String beforeRef, String atRef) {
        Instant before = Instant.parse(beforeRef).minusSeconds(1);
        Instant at = Instant.parse(atRef);
        Instant after = at.plusSeconds(1);
        beforeReply = checkAt(code, before);
        atReply = checkAt(code, at);
        afterReply = checkAt(code, after);
    }

    @Тогда("до границы применимость равна {word} с причиной {string}")
    public void assertBeforeBoundary(String applicable, String reason) {
        assertCheckReply(beforeReply, AcceptanceClient.parseStrictBoolean(applicable), reason);
    }

    @И("в момент границы и через 1 секунду после применимость равна {word} с причиной {string}")
    public void assertAtAndAfterBoundary(String applicable, String reason) {
        boolean expected = AcceptanceClient.parseStrictBoolean(applicable);
        assertCheckReply(atReply, expected, reason);
        assertCheckReply(afterReply, expected, reason);
    }

    @Когда("клиент проверяет промокод {string} вокруг московских суток даты {string}")
    public void checkAroundMoscowDay(String code, String moscowDate) {
        LocalDate date = LocalDate.parse(moscowDate);
        beforeReply = checkAt(code, date.atStartOfDay(MOSCOW).minusMinutes(1).toInstant());
        dayStartReply = checkAt(code, date.atStartOfDay(MOSCOW).toInstant());
        dayEndReply = checkAt(code, date.atTime(23, 59).atZone(MOSCOW).toInstant());
        afterReply = checkAt(code, date.plusDays(1).atStartOfDay(MOSCOW).toInstant());
    }

    @Тогда("за 1 минуту до начала суток причина равна {string}, в 00:00 и 23:59 этих суток промокод применим, а в 00:00 следующих суток причина равна {string}")
    public void assertOneDayMoscowChecks(String beforeReason, String afterReason) {
        assertCheckReply(beforeReply, false, beforeReason);
        assertCheckReply(dayStartReply, true, "null");
        assertCheckReply(dayEndReply, true, "null");
        assertCheckReply(afterReply, false, afterReason);
    }

    @Когда("клиент проверяет промокод {string} для смешанной корзины с акционным товаром {string} и неакционным товаром на сумму {string} и на 0.01 меньше")
    public void checkMixedCartAtAndBelowMinOrder(String code, String promoPrice, String eligibleAmount) {
        String exactCart = newCart();
        addProductToCart(exactCart, promoPrice, true, 1);
        addProductToCart(exactCart, eligibleAmount, false, 1);
        exactAmountReply = client.get("/api/carts/" + exactCart + "/promo-check?code="
                + AcceptanceClient.encodeSegment(code));

        String belowPrice = new BigDecimal(eligibleAmount).subtract(KOPECK).toPlainString();
        String belowCart = newCart();
        addProductToCart(belowCart, promoPrice, true, 1);
        addProductToCart(belowCart, belowPrice, false, 1);
        belowAmountReply = client.get("/api/carts/" + belowCart + "/promo-check?code="
                + AcceptanceClient.encodeSegment(code));
    }

    @Тогда("при полной неакционной сумме промокод применим")
    public void assertFullEligibleAmountApplicable() {
        assertCheckReply(exactAmountReply, true, "null");
    }

    @И("при сумме на 0.01 меньше возвращается причина {string}")
    public void assertBelowMinOrderReason(String reason) {
        assertCheckReply(belowAmountReply, false, reason);
    }

    @Когда("клиент проверяет применимость промокода со случаем {string}")
    public void checkPriorityCase(String caseName) {
        clock.set(Instant.parse("2027-07-01T12:00:00Z"));
        String code = setupPriorityCase(caseName);
        lastReply = client.get("/api/carts/" + cartId + "/promo-check?code=" + AcceptanceClient.encodeSegment(code));
    }

    @Тогда("ответ проверки имеет статус 200 с применимостью {word} и причиной {string}")
    public void assertCheckOutcome(String applicable, String reason) {
        assertCheckReply(lastReply, AcceptanceClient.parseStrictBoolean(applicable), reason);
    }

    @Когда("клиент выполняет проверку применимости со случаем {string}")
    public void checkErrorCase(String caseName) {
        lastReply = switch (caseName) {
            case "несуществующая корзина missing-cart с кодом SUMMER10" ->
                    client.get("/api/carts/missing-cart/promo-check?code=SUMMER10");
            case "существующая корзина без параметра code" -> client.get("/api/carts/" + newCart() + "/promo-check");
            case "существующая корзина с пустым параметром code" ->
                    client.get("/api/carts/" + newCart() + "/promo-check?code=");
            case "существующая корзина с code из одних пробелов" ->
                    client.get("/api/carts/" + newCart() + "/promo-check?code=%20%20%20");
            case "несуществующая корзина missing-cart без параметра code" ->
                    client.get("/api/carts/missing-cart/promo-check");
            case "несуществующая корзина missing-cart с пустым параметром code" ->
                    client.get("/api/carts/missing-cart/promo-check?code=");
            default -> throw new IllegalArgumentException("Unknown error case: " + caseName);
        };
    }

    @Тогда("ответ проверки имеет статус {int}, ошибку {string} и подробность {string}")
    public void assertErrorCheck(int status, String error, String detail) {
        assertEquals(status, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        assertEquals(error, json.get("error").asString(), lastReply.body());
        assertEquals(detail, json.get("detail").asString(), lastReply.body());
    }

    private String setupPriorityCase(String caseName) {
        cartId = newCart();
        return switch (caseName) {
            case "промокода нет при пустой корзине" -> "MISSING10";
            case "неактивный промокод до даты начала при пустой корзине" -> {
                createPromo("CASE1", "PERCENT", "false", "2027-08-01", "2027-08-31", "0.00");
                yield "CASE1";
            }
            case "неактивный истёкший промокод при сумме ниже порога" -> {
                createPromo("CASE2", "PERCENT", "false", "2027-05-01", "2027-05-31", "1000.00");
                addProductToCart(cartId, "500.00", false, 1);
                yield "CASE2";
            }
            case "активный промокод до даты начала при пустой корзине" -> {
                createPromo("CASE3", "PERCENT", "true", "2027-08-01", "2027-08-31", "0.00");
                yield "CASE3";
            }
            case "активный истёкший промокод при корзине только из акционных товаров" -> {
                createPromo("CASE4", "PERCENT", "true", "2027-05-01", "2027-05-31", "0.00");
                addProductToCart(cartId, "500.00", true, 1);
                yield "CASE4";
            }
            case "активный промокод в сроке с порогом 1000.00 при пустой корзине" -> {
                createPromo("CASE5", "PERCENT", "true", "2027-06-01", "2027-08-31", "1000.00");
                yield "CASE5";
            }
            case "активный промокод в сроке с порогом 0.00 при корзине только из акционных товаров" -> {
                createPromo("CASE6", "PERCENT", "true", "2027-06-01", "2027-08-31", "0.00");
                addProductToCart(cartId, "500.00", true, 1);
                yield "CASE6";
            }
            case "активный промокод в сроке с порогом 1000.00 при неакционной сумме 999.99" -> {
                createPromo("CASE7", "PERCENT", "true", "2027-06-01", "2027-08-31", "1000.00");
                addProductToCart(cartId, "999.99", false, 1);
                yield "CASE7";
            }
            case "активный промокод в сроке с порогом 0.00 при неакционной сумме 0.01" -> {
                createPromo("CASE8", "PERCENT", "true", "2027-06-01", "2027-08-31", "0.00");
                addProductToCart(cartId, "0.01", false, 1);
                yield "CASE8";
            }
            case "активный промокод в сроке с порогом 1000.00 при двух неакционных товарах по 500.00 и акционном 5000.00" -> {
                createPromo("CASE9", "PERCENT", "true", "2027-06-01", "2027-08-31", "1000.00");
                addProductToCart(cartId, "500.00", false, 1);
                addProductToCart(cartId, "500.00", false, 1);
                addProductToCart(cartId, "5000.00", true, 1);
                yield "CASE9";
            }
            default -> throw new IllegalArgumentException("Unknown priority case: " + caseName);
        };
    }

    private Reply checkAt(String code, Instant instant) {
        clock.set(instant);
        return client.get("/api/carts/" + cartId + "/promo-check?code=" + AcceptanceClient.encodeSegment(code));
    }

    private String newCart() {
        Reply reply = client.postRaw("/api/carts", "");
        assertEquals(201, reply.status(), reply.body());
        return reply.json().get("id").asString();
    }

    private void addProductToCart(String targetCartId, String price, boolean promotional, int quantity) {
        String sku = "SKU-" + (++skuCounter);
        Map<String, Object> product = Map.of("sku", sku, "name", "Item " + skuCounter, "price", price,
                "promotional", promotional);
        assertEquals(201, client.postJson("/api/products", product).status());
        Map<String, Object> item = Map.of("sku", sku, "quantity", quantity);
        assertEquals(200, client.postJson("/api/carts/" + targetCartId + "/items", item).status());
    }

    private static void assertCheckReply(Reply reply, boolean expectedApplicable, String expectedReason) {
        assertEquals(200, reply.status(), reply.body());
        assertApplicableAndReason(reply.json(), expectedApplicable, expectedReason);
    }

    private static void assertApplicableAndReason(JsonNode json, boolean expectedApplicable, String expectedReason) {
        assertEquals(expectedApplicable, json.get("applicable").asBoolean(), json.toString());
        JsonNode reasonNode = json.get("reason");
        if ("null".equals(expectedReason)) {
            assertTrue(reasonNode != null && reasonNode.isNull(), json.toString());
            return;
        }
        assertFalse(reasonNode == null || reasonNode.isNull(), json.toString());
        assertEquals(expectedReason, reasonNode.asString(), json.toString());
    }
}
