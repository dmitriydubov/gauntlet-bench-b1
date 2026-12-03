package com.example.checkout.acceptance;

import static com.example.checkout.acceptance.CartPromoAssertions.assertBoundaryCart;
import static com.example.checkout.acceptance.CartPromoAssertions.assertCapReply;
import static com.example.checkout.acceptance.CartPromoAssertions.assertCartWithPromo;
import static com.example.checkout.acceptance.CartPromoAssertions.assertCartWithoutPromo;
import static com.example.checkout.acceptance.CartPromoAssertions.assertPromoObject;
import static com.example.checkout.acceptance.CartPromoAssertions.assertReplacedReply;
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
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.JsonNode;

/**
 * Шаги приёмки для применения и снятия промокода корзины и расчёта скидки.
 */
public class CartPromoSteps {

    private static final BigDecimal KOPECK = new BigDecimal("0.01");

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;
    private final CartPromoCases cases;
    private final CartPromoRefusalCases refusalCases;

    private Reply lastReply;
    private Reply belowCapReply;
    private Reply exactCapReply;
    private Reply aboveCapReply;
    private String belowCapExpected;
    private Reply beforeBoundaryReply;
    private Reply atBoundaryGetReply;
    private Reply atBoundaryAddReply;
    private Reply atBoundaryAfterAddGetReply;

    @Autowired
    public CartPromoSteps(@Value("${local.server.port}") int port, MutableClock clock, AcceptanceCartState state) {
        this.client = new AcceptanceClient(port);
        this.clock = clock;
        this.state = state;
        this.cases = new CartPromoCases(client, clock, state);
        this.refusalCases = new CartPromoRefusalCases(client, clock, state);
    }

    @Дано("существует промокод {string} с типом {string}, значением {string}, активностью {word}, сроком с {string} по {string} и минимальной суммой {string}")
    public void createPromoWithValue(
            String code, String type, String value, String active,
            String validFrom, String validTo, String minOrder) {
        state.createPromo(client, code, type, value, AcceptanceClient.parseStrictBoolean(active),
                validFrom, validTo, minOrder);
    }

    @И("акционные товары в корзине составляют {string}")
    public void addPromotionalAmount(String amount) {
        BigDecimal value = new BigDecimal(amount);
        if (value.signum() < 0) {
            throw new IllegalArgumentException("Promotional amount must not be negative: " + amount);
        }
        if (value.signum() > 0) {
            state.addProduct(client, state.ensureCart(client), amount, true, 1);
        }
    }

    @И("к корзине применён промокод {string}")
    public void givenPromoApplied(String code) {
        Reply reply = client.postJson("/api/carts/" + state.cartId() + "/promo-code", Map.of("code", code));
        assertEquals(200, reply.status(), reply.body());
    }

    @Когда("клиент подготавливает корзину без промокода со случаем {string}")
    public void prepareCartWithoutPromo(String caseName) {
        lastReply = cases.prepareCartWithoutPromo(caseName);
    }

    @Когда("клиент применяет к корзине промокод с пробелами по краям вокруг кода {string}")
    public void applyWithSpaces(String code) {
        lastReply = client.postJson("/api/carts/" + state.cartId() + "/promo-code",
                Map.of("code", "  " + code + "  "));
    }

    @Когда("клиент применяет к корзине промокод {string}")
    public void applyCode(String code) {
        lastReply = client.postJson("/api/carts/" + state.cartId() + "/promo-code", Map.of("code", code));
    }

    @Когда("клиент применяет промокод со случаем ограничения {string}")
    public void applyCappedCase(String caseName) {
        lastReply = cases.applyCappedCase(caseName);
    }

    @Когда("клиент снимает промокод для корзины со случаем {string}")
    public void removePromoCase(String caseName) {
        lastReply = cases.removePromoCase(caseName);
    }

    @Когда("клиент пополняет корзину с закреплённым промокодом со случаем {string}")
    public void refillWithPromoCase(String caseName) {
        lastReply = cases.refillWithPromoCase(caseName);
    }

    @Когда("клиент проверяет границу потолка 30 % для корзины с неакционной суммой {string} и акционной суммой {string} при потолке {string}")
    public void checkCapBoundary(String nonPromo, String promoAmount, String capText) {
        String id = state.createCart(client).json().get("id").asString();
        state.addProduct(client, id, nonPromo, false, 1);
        BigDecimal promoValue = new BigDecimal(promoAmount);
        if (promoValue.signum() < 0) {
            throw new IllegalArgumentException("Promotional amount must not be negative: " + promoAmount);
        }
        if (promoValue.signum() > 0) {
            state.addProduct(client, id, promoAmount, true, 1);
        }
        BigDecimal cap = new BigDecimal(capText);
        belowCapExpected = cap.subtract(KOPECK).toPlainString();
        String above = cap.add(KOPECK).toPlainString();
        state.createPromo(client, "BELOWCAP", "FIXED", belowCapExpected, true, "2027-06-01", "2027-08-31", "0.00");
        state.createPromo(client, "EXACTCAP", "FIXED", capText, true, "2027-06-01", "2027-08-31", "0.00");
        state.createPromo(client, "ABOVECAP", "FIXED", above, true, "2027-06-01", "2027-08-31", "0.00");
        belowCapReply = client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", "BELOWCAP"));
        exactCapReply = client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", "EXACTCAP"));
        aboveCapReply = client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", "ABOVECAP"));
    }

    @Тогда("сумма корзины равна {string}, скидка на 0.01 ниже потолка применяется целиком, равная потолку даёт {string}, а на 0.01 выше ограничивается значением {string}")
    public void assertCapBoundary(String expectedSubtotal, String expectedExact, String expectedAbove) {
        assertCapReply(belowCapReply, expectedSubtotal, belowCapExpected);
        assertCapReply(exactCapReply, expectedSubtotal, expectedExact);
        assertCapReply(aboveCapReply, expectedSubtotal, expectedAbove);
    }

    @Когда("клиент применяет {string} к корзине на {string} за 1 секунду до момента UTC {string}, переводит часы на {string}, читает корзину и добавляет неакционный товар на {string}")
    public void applyAndExpireAtBoundary(
            String code, String initialPrice, String beforeBoundaryUtc, String atBoundaryUtc, String addedPrice) {
        clock.set(Instant.parse(beforeBoundaryUtc).minusSeconds(1));
        String id = state.createCart(client).json().get("id").asString();
        state.addProduct(client, id, initialPrice, false, 1);
        beforeBoundaryReply = client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", code));

        clock.set(Instant.parse(atBoundaryUtc));
        atBoundaryGetReply = client.get("/api/carts/" + id);
        atBoundaryAddReply = state.addProduct(client, id, addedPrice, false, 1);
        atBoundaryAfterAddGetReply = client.get("/api/carts/" + id);
    }

    @Когда("клиент пытается применить неприменимый промокод со случаем {string}")
    public void applyInapplicableCase(String caseName) {
        lastReply = refusalCases.inapplicableCase(caseName);
    }

    @Когда("клиент отправляет ошибочный запрос управления промокодом корзины со случаем {string}")
    public void sendErrorRequestCase(String caseName) {
        lastReply = refusalCases.errorRequestCase(caseName);
    }

    @Тогда("ответ операции с корзиной имеет статус {int}, сумму {string}, сумму без акционных товаров {string}, промокод null, скидку {string} и итог {string}")
    public void assertCartReplyWithoutPromo(
            int status, String subtotal, String eligibleSubtotal, String discount, String total) {
        assertCartWithoutPromo(lastReply, status, subtotal, eligibleSubtotal, discount, total);
    }

    @И("чтение корзины возвращает статус {int} с суммой {string}, суммой без акционных товаров {string}, промокодом null, скидкой {string} и итогом {string}")
    public void assertGetCartWithoutPromo(
            int status, String subtotal, String eligibleSubtotal, String discount, String total) {
        Reply read = client.get("/api/carts/" + state.cartId());
        assertCartWithoutPromo(read, status, subtotal, eligibleSubtotal, discount, total);
    }

    @Тогда("ответ операции с корзиной имеет статус {int}, сумму {string}, сумму без акционных товаров {string}, промокод {string} с применимостью {word} и причиной null, скидку {string} и итог {string}")
    public void assertCartReplyWithPromo(
            int status, String subtotal, String eligibleSubtotal, String code,
            String applicable, String discount, String total) {
        assertCartWithPromo(lastReply, status, subtotal, eligibleSubtotal, code,
                AcceptanceClient.parseStrictBoolean(applicable), "null", discount, total);
    }

    @И("чтение корзины возвращает статус {int} с суммой {string}, суммой без акционных товаров {string}, промокодом {string} с применимостью {word} и причиной null, скидкой {string} и итогом {string}")
    public void assertGetCartWithPromo(
            int status, String subtotal, String eligibleSubtotal, String code,
            String applicable, String discount, String total) {
        Reply read = client.get("/api/carts/" + state.cartId());
        assertCartWithPromo(read, status, subtotal, eligibleSubtotal, code,
                AcceptanceClient.parseStrictBoolean(applicable), "null", discount, total);
    }

    @Тогда("до границы промокод {string} применим со скидкой {string} и итогом {string}")
    public void assertBeforeBoundaryApplicable(String code, String discount, String total) {
        assertEquals(200, beforeBoundaryReply.status(), beforeBoundaryReply.body());
        JsonNode json = beforeBoundaryReply.json();
        assertPromoObject(json.get("promo"), code, true, "null", beforeBoundaryReply.body());
        assertEquals(discount, json.get("discount").asString(), beforeBoundaryReply.body());
        assertEquals(total, json.get("total").asString(), beforeBoundaryReply.body());
    }

    @И("на границе при чтении корзины промокод {string} остаётся закреплённым с применимостью {word}, причиной {string}, скидкой {string} и итогом {string}")
    public void assertAtBoundaryGet(String code, String applicable, String reason, String discount, String total) {
        assertEquals(200, atBoundaryGetReply.status(), atBoundaryGetReply.body());
        JsonNode json = atBoundaryGetReply.json();
        assertPromoObject(json.get("promo"), code, AcceptanceClient.parseStrictBoolean(applicable),
                reason, atBoundaryGetReply.body());
        assertEquals(discount, json.get("discount").asString(), atBoundaryGetReply.body());
        assertEquals(total, json.get("total").asString(), atBoundaryGetReply.body());
    }

    @И("при пополнении и повторном чтении корзины на границе промокод {string} остаётся закреплённым с применимостью {word}, причиной {string}, скидкой {string}, суммой {string} и итогом {string}")
    public void assertAtBoundaryAddAndGet(
            String code, String applicable, String reason, String discount, String subtotal, String total) {
        boolean expectedApplicable = AcceptanceClient.parseStrictBoolean(applicable);
        assertBoundaryCart(atBoundaryAddReply, code, expectedApplicable, reason, discount, subtotal, total);
        assertBoundaryCart(atBoundaryAfterAddGetReply, code, expectedApplicable, reason, discount, subtotal, total);
    }

    @И("при замене истёкшего промокода действующим {string} на границе ответ имеет статус {int}, промокод {string} с применимостью {word} и причиной null, скидку {string} и итог {string}")
    public void replaceExpiredAtBoundary(
            String replacementCode, int status, String expectedCode, String applicable, String discount, String total) {
        Reply replaced = client.postJson("/api/carts/" + state.cartId() + "/promo-code",
                Map.of("code", replacementCode));
        boolean expectedApplicable = AcceptanceClient.parseStrictBoolean(applicable);
        assertReplacedReply(replaced, status, expectedCode, expectedApplicable, discount, total);
        Reply read = client.get("/api/carts/" + state.cartId());
        assertReplacedReply(read, 200, expectedCode, expectedApplicable, discount, total);
    }

    @Тогда("ответ операции с промокодом имеет статус {int}, ошибку {string} и подробность {string}")
    public void assertErrorReply(int status, String error, String detail) {
        assertEquals(status, lastReply.status(), lastReply.body());
        JsonNode json = lastReply.json();
        assertEquals(error, json.get("error").asString(), lastReply.body());
        assertEquals(detail, json.get("detail").asString(), lastReply.body());
    }

    @И("после отказа чтение корзины подтверждает сохранённый промокод {string}, применимость {string} и скидку {string}")
    public void assertPreservedPromoAfterRefusal(
            String expectedCode, String expectedApplicable, String expectedDiscount) {
        Reply read = client.get("/api/carts/" + state.cartId());
        assertEquals(200, read.status(), read.body());
        JsonNode json = read.json();
        JsonNode promo = json.get("promo");
        if ("null".equals(expectedCode)) {
            assertEquals("null", expectedApplicable, read.body());
            assertTrue(json.has("promo") && promo != null && promo.isNull(), read.body());
        } else {
            assertFalse(promo == null || promo.isNull(), read.body());
            assertEquals(expectedCode, promo.get("code").asString(), read.body());
            assertEquals(AcceptanceClient.parseStrictBoolean(expectedApplicable),
                    promo.get("applicable").asBoolean(), read.body());
        }
        assertEquals(expectedDiscount, json.get("discount").asString(), read.body());
    }
}
