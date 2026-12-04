package com.example.checkout.acceptance;

import static com.example.checkout.acceptance.CartPromoAssertions.assertPromoObject;
import static com.example.checkout.acceptance.OrderAssertions.assertError;
import static com.example.checkout.acceptance.OrderAssertions.assertOrderAndReread;
import static com.example.checkout.acceptance.OrderAssertions.assertOrderFields;
import static com.example.checkout.acceptance.OrderAssertions.assertOrderRelation;
import static com.example.checkout.acceptance.OrderAssertions.assertPromoCodeField;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import com.example.checkout.acceptance.OrderIdempotencyCases.ConflictResult;
import com.example.checkout.acceptance.OrderIdempotencyCases.KeyComparisonResult;
import com.example.checkout.acceptance.OrderPromoCases.RefusalResult;
import com.example.checkout.acceptance.OrderPromoCases.UsageExhaustionResult;
import io.cucumber.java.ru.И;
import io.cucumber.java.ru.Когда;
import io.cucumber.java.ru.Тогда;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import tools.jackson.databind.JsonNode;

/**
 * Шаги приёмки для оформления заказов с промокодами, учёта лимита использований и идемпотентности.
 */
public class OrderPromoSteps {

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;
    private final OrderPromoCases promoCases;
    private final OrderIdempotencyCases idempotencyCases;
    private final OrderInvalidCases invalidCases;

    private Reply lastReply;
    private JsonNode lastOrderJson;
    private List<Reply> replyList;
    private UsageExhaustionResult exhaustionResult;
    private RefusalResult refusalResult;
    private KeyComparisonResult keyComparisonResult;
    private ConflictResult conflictResult;

    @Autowired
    public OrderPromoSteps(@Value("${local.server.port}") int port, MutableClock clock, AcceptanceCartState state) {
        this.client = new AcceptanceClient(port);
        this.clock = clock;
        this.state = state;
        this.promoCases = new OrderPromoCases(client, clock, state);
        this.idempotencyCases = new OrderIdempotencyCases(client, clock, state);
        this.invalidCases = new OrderInvalidCases(client, state);
    }

    @Когда("клиент дважды оформляет заказ без промокода со случаем {string}")
    public void placeTwiceWithoutPromo(String caseName) {
        replyList = promoCases.placeTwiceWithoutPromo(caseName);
    }

    @Тогда("первый заказ имеет статус {int}, сумму {string}, промокод null, скидку {string}, итог {string} и совпадает при чтении")
    public void assertFirstOrderWithoutPromo(int status, String subtotal, String discount, String total) {
        lastOrderJson = assertOrderAndReread(client, replyList.get(0), status, subtotal, "null", discount, total);
    }

    @И("повторный запрос имеет статус {int} и создаёт {string} заказ с тем же итогом {string}")
    public void assertSecondOrderWithoutPromo(int expectedStatus, String relation, String expectedTotal) {
        Reply second = replyList.get(1);
        assertEquals(expectedStatus, second.status(), second.body());
        JsonNode secondJson = second.json();
        assertOrderRelation(lastOrderJson, secondJson, relation, second.body());
        assertEquals(expectedTotal, secondJson.get("total").asString(), second.body());
    }

    @Когда("клиент оформляет заказ для текущей корзины")
    public void placeForCurrentCart() {
        lastReply = client.postJson("/api/orders", Map.of("cartId", state.cartId()));
    }

    @Когда("клиент оформляет заказ с промокодом со случаем ограничения {string}")
    public void placeCappedCase(String caseName) {
        lastReply = promoCases.placeCappedCase(caseName);
    }

    @Тогда("ответ заказа имеет статус {int}, сумму {string}, промокод {string}, скидку {string}, итог {string} и совпадает при чтении")
    public void assertOrderReply(int status, String subtotal, String promoCode, String discount, String total) {
        lastOrderJson = assertOrderAndReread(client, lastReply, status, subtotal, promoCode, discount, total);
    }

    @И("чтение промокода {string} показывает лимит {int} и использований {int}")
    public void assertPromoUsage(String code, int expectedLimit, int expectedUsed) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(code));
        assertEquals(200, read.status(), read.body());
        JsonNode json = read.json();
        assertEquals(expectedLimit, json.get("usageLimit").asInt(), read.body());
        assertEquals(expectedUsed, json.get("usedCount").asInt(), read.body());
    }

    @И("после пополнения корзины и истечения срока промокода чтение заказа возвращает прежнюю сумму {string}, промокод {string}, скидку {string} и итог {string}")
    public void assertOrderUnchangedAfterCartUpdateAndExpiry(
            String subtotal, String promoCode, String discount, String total) {
        state.addProduct(client, state.cartId(), "500.00", false, 1);
        clock.set(Instant.parse("2027-09-01T12:00:00Z"));
        Reply reread = client.get("/api/orders/" + lastOrderJson.get("id").asString());
        assertEquals(200, reread.status(), reread.body());
        assertOrderFields(reread.json(), subtotal, promoCode, discount, total, reread.body());
        assertEquals(lastOrderJson.get("items"), reread.json().get("items"), reread.body());
    }

    @Когда("клиент исчерпывает промокод {string} с порогом {string} и лимитом {int}, затем пытается оформить ещё один заказ и проверяет промокод для другой корзины со случаем {string}")
    public void exhaustUsageLimit(String code, String minOrder, int limit, String otherCartCase) {
        exhaustionResult = promoCases.exhaustUsageLimit(code, minOrder, limit, otherCartCase);
    }

    @Тогда("первые {int} заказов созданы со статусом 201, а следующий заказ отклоняется со статусом 422, ошибкой {string} и подробностью {string}")
    public void assertUsageExhaustion(int expectedLimit, String error, String detail) {
        assertEquals(expectedLimit, exhaustionResult.created().size());
        Set<String> ids = new HashSet<>();
        for (Reply reply : exhaustionResult.created()) {
            assertEquals(201, reply.status(), reply.body());
            ids.add(reply.json().get("id").asString());
        }
        assertEquals(expectedLimit, ids.size());
        assertError(exhaustionResult.excess(), 422, error, detail);
    }

    @И("чтение исходной корзины показывает промокод {string} с применимостью {word}, причиной {string}, скидкой {string} и итогом {string}")
    public void assertInitialCartExhausted(
            String code, String applicable, String reason, String discount, String total) {
        Reply read = exhaustionResult.initialCartRead();
        assertEquals(200, read.status(), read.body());
        JsonNode json = read.json();
        assertPromoObject(json.get("promo"), code, AcceptanceClient.parseStrictBoolean(applicable), reason, read.body());
        assertEquals(discount, json.get("discount").asString(), read.body());
        assertEquals(total, json.get("total").asString(), read.body());
    }

    @И("для другой корзины применение промокода {string} возвращает 422 с ошибкой {string} и подробностью {string}, а проверка применимости возвращает 200 с применимостью {word} и причиной {string}")
    public void assertOtherCartUsageLimit(
            String code, String error, String detail, String applicable, String reason) {
        assertError(exhaustionResult.otherApply(), 422, error, detail);
        Reply check = exhaustionResult.otherCheck();
        assertEquals(200, check.status(), check.body());
        assertPromoObject(check.json(), code, AcceptanceClient.parseStrictBoolean(applicable), reason, check.body());
    }

    @Когда("{int} клиентов одновременно оформляют заказы с общим промокодом {string} и лимитом {int}")
    public void concurrentUsageOrders(int totalRequests, String code, int limit) {
        replyList = promoCases.concurrentUsageRace(totalRequests, code, limit);
    }

    @Тогда("ровно {int} заказов имеют статус 201 с уникальными id и скидкой {string}, а ровно {int} запросов возвращают 422 с ошибкой {string} и подробностью {string}")
    public void assertConcurrentUsage(
            int expectedCreated, String discount, int expectedRefused, String error, String detail) {
        Set<String> createdIds = new HashSet<>();
        int refused = 0;
        for (Reply reply : replyList) {
            if (reply.status() == 201) {
                JsonNode json = reply.json();
                assertEquals(discount, json.get("discount").asString(), reply.body());
                createdIds.add(json.get("id").asString());
            } else {
                assertError(reply, 422, error, detail);
                refused++;
            }
        }
        assertEquals(expectedCreated, createdIds.size());
        assertEquals(expectedRefused, refused);
    }

    @Когда("клиент пытается оформить заказ с отказом со случаем {string}")
    public void attemptRefusedOrder(String caseName) {
        refusalResult = promoCases.refusalCase(caseName);
        lastReply = refusalResult.reply();
    }

    @Тогда("ответ оформления заказа имеет статус {int}, ошибку {string} и подробность {string}")
    public void assertOrderError(int status, String error, String detail) {
        String expectedDetail = "id созданной корзины".equals(detail) ? state.cartId() : detail;
        assertError(lastReply, status, error, expectedDetail);
    }

    @И("число использований проверяемого промокода остаётся равным {int}")
    public void assertTrackedPromoUsedCount(int expectedUsed) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(refusalResult.promoCode()));
        assertEquals(200, read.status(), read.body());
        assertEquals(expectedUsed, read.json().get("usedCount").asInt(), read.body());
    }

    @Когда("клиент оформляет заказ с idempotencyKey и повторяет запрос с тем же ключом и cartId со случаем {string}")
    public void placeAndReplay(String caseName) {
        replyList = idempotencyCases.replayCase(caseName);
    }

    @Тогда("первый заказ имеет статус 201, а повторный запрос возвращает статус 200 с тем же заказом, промокодом {string}, скидкой {string} и итогом {string}")
    public void assertReplayMatches(String promoCode, String discount, String total) {
        Reply first = replyList.get(0);
        Reply second = replyList.get(1);
        assertEquals(201, first.status(), first.body());
        assertEquals(200, second.status(), second.body());
        JsonNode firstJson = first.json();
        JsonNode secondJson = second.json();
        assertEquals(firstJson, secondJson, second.body());
        assertPromoCodeField(secondJson, promoCode, second.body());
        assertEquals(discount, secondJson.get("discount").asString(), second.body());
        assertEquals(total, secondJson.get("total").asString(), second.body());
    }

    @И("число использований промокода {string} равно {int}")
    public void assertPromoUsedCount(String code, int expectedUsed) {
        Reply read = client.get("/api/promo-codes/" + AcceptanceClient.encodeSegment(code));
        assertEquals(200, read.status(), read.body());
        assertEquals(expectedUsed, read.json().get("usedCount").asInt(), read.body());
    }

    @Когда("{int} одновременных запросов оформляют заказ для одной корзины с одним idempotencyKey и промокодом {string} с лимитом {int}")
    public void concurrentIdempotentOrders(int totalRequests, String code, int limit) {
        replyList = idempotencyCases.concurrentIdempotency(totalRequests, code, limit);
    }

    @Тогда("ровно 1 запрос возвращает статус 201, ровно {int} запросов возвращают статус 200 и все ответы содержат одинаковый id заказа")
    public void assertConcurrentIdempotency(int expectedReplays) {
        int created = 0;
        int replayed = 0;
        Set<String> ids = new HashSet<>();
        for (Reply reply : replyList) {
            if (reply.status() == 201) {
                created++;
            } else {
                assertEquals(200, reply.status(), reply.body());
                replayed++;
            }
            ids.add(reply.json().get("id").asString());
        }
        assertEquals(1, created);
        assertEquals(expectedReplays, replayed);
        assertEquals(1, ids.size());
    }

    @Когда("клиент проверяет сравнение idempotencyKey со случаем {string}")
    public void compareIdempotencyKeys(String caseName) {
        keyComparisonResult = idempotencyCases.compareKeyCase(caseName);
    }

    @Тогда("первый заказ имеет статус 201, второй запрос на ту же корзину имеет статус {int} и {string} заказ, а запрос с тем же ключом для другой корзины возвращает 409 {string} с точным ключом в detail")
    public void assertKeyComparison(int expectedSecondStatus, String relation, String conflictError) {
        assertEquals(201, keyComparisonResult.first().status(), keyComparisonResult.first().body());
        assertEquals(expectedSecondStatus, keyComparisonResult.second().status(), keyComparisonResult.second().body());
        assertOrderRelation(keyComparisonResult.first().json(), keyComparisonResult.second().json(),
                relation, keyComparisonResult.second().body());
        assertError(keyComparisonResult.conflict(), 409, conflictError, keyComparisonResult.exactKey());
    }

    @Когда("клиент оформляет заказ с ключом {string}, а затем отправляет запрос с тем же ключом для другой корзины со случаем {string}")
    public void conflictOnOtherCart(String key, String caseName) {
        conflictResult = idempotencyCases.conflictCase(key, caseName);
    }

    @Тогда("конфликтный запрос возвращает статус 409, ошибку {string} и подробность {string}")
    public void assertConflictReply(String error, String detail) {
        assertError(conflictResult.conflictReply(), 409, error, detail);
    }

    @И("исходный заказ остаётся неизменным при чтении, а число использований промокода {string} остаётся равным {int}")
    public void assertOriginalOrderAndUsageUnchanged(String promoCode, int expectedUsed) {
        Reply read = client.get("/api/orders/" + conflictResult.originalOrder().get("id").asString());
        assertEquals(200, read.status(), read.body());
        assertEquals(conflictResult.originalOrder(), read.json(), read.body());
        assertPromoUsedCount(promoCode, expectedUsed);
    }

    @Когда("клиент получает отказ при оформлении заказа с idempotencyKey, устраняет причину и повторяет запрос с тем же ключом со случаем {string}")
    public void recoverAfterRefusal(String caseName) {
        replyList = idempotencyCases.recoveryCase(caseName);
    }

    @Тогда("первый запрос возвращает статус {int}, ошибку {string} и подробность {string}")
    public void assertFirstRefusal(int status, String error, String detail) {
        String expectedDetail = "id созданной корзины".equals(detail) ? state.cartId() : detail;
        assertError(replyList.get(0), status, error, expectedDetail);
    }

    @И("повторный запрос с тем же idempotencyKey создаёт заказ со статусом 201, а следующий повтор для той же корзины возвращает статус 200 с тем же заказом")
    public void assertRecoveryAndReplay() {
        assertEquals(201, replyList.get(1).status(), replyList.get(1).body());
        assertEquals(200, replyList.get(2).status(), replyList.get(2).body());
        assertEquals(replyList.get(1).json(), replyList.get(2).json(), replyList.get(2).body());
    }

    @Когда("клиент отправляет некорректный запрос оформления заказа со случаем {string}")
    public void sendInvalidOrderRequest(String caseName) {
        lastReply = invalidCases.sendInvalid(caseName);
    }
}
