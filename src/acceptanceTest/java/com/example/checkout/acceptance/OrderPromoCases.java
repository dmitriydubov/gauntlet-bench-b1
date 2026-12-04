package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Подготовка и выполнение сценариев заказов с промокодами, потолком скидки, лимитом и отказами.
 */
final class OrderPromoCases {

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;

    OrderPromoCases(AcceptanceClient client, MutableClock clock, AcceptanceCartState state) {
        this.client = client;
        this.clock = clock;
        this.state = state;
    }

    List<Reply> placeTwiceWithoutPromo(String caseName) {
        return switch (caseName) {
            case "оба запроса без поля idempotencyKey на корзине 1000.00" -> {
                String id = cartWithItem("1000.00");
                yield List.of(placeOrder(id), placeOrder(id));
            }
            case "оба запроса с idempotencyKey равным null на корзине 500.00" -> {
                String id = cartWithItem("500.00");
                yield List.of(placeOrderWithNullKey(id), placeOrderWithNullKey(id));
            }
            case "первый запрос без idempotencyKey, второй с null на корзине 750.50" -> {
                String id = cartWithItem("750.50");
                yield List.of(placeOrder(id), placeOrderWithNullKey(id));
            }
            case "оба запроса с валидным idempotencyKey на корзине 1500.00" -> {
                String id = cartWithItem("1500.00");
                yield List.of(placeOrder(id, "no-promo-key"), placeOrder(id, "no-promo-key"));
            }
            default -> throw new IllegalArgumentException("Unknown no-promo case: " + caseName);
        };
    }

    Reply placeCappedCase(String caseName) {
        return switch (caseName) {
            case "WELCOME (FIXED 500 и minOrderAmount 1000) на неакционной корзине 1000.00" ->
                    createPromoApplyAndOrder("WELCOME", "FIXED", "500.00", "1000.00", "1000.00", null);
            case "FIX500 (FIXED 500) на смешанной корзине 200.00 неакционных и 800.00 акционных" ->
                    createPromoApplyAndOrder("FIX500", "FIXED", "500.00", "0.00", "200.00", "800.00");
            case "FIX500 (FIXED 500) на смешанной корзине 900.00 неакционных и 100.00 акционных" ->
                    createPromoApplyAndOrder("FIX500", "FIXED", "500.00", "0.00", "900.00", "100.00");
            case "HALF50 (PERCENT 50) на неакционной корзине 10.05 (потолок 3.015 округляется до 3.02)" ->
                    createPromoApplyAndOrder("HALF50", "PERCENT", "50", "0.00", "10.05", null);
            case "HALF50 (PERCENT 50) на неакционной корзине 10.15 (потолок 3.045 округляется до 3.04)" ->
                    createPromoApplyAndOrder("HALF50", "PERCENT", "50", "0.00", "10.15", null);
            default -> throw new IllegalArgumentException("Unknown capped order case: " + caseName);
        };
    }

    UsageExhaustionResult exhaustUsageLimit(String code, String minOrder, int limit, String otherCartCase) {
        state.createPromoWithLimit(client, code, "PERCENT", "10", true,
                "2027-06-01", "2027-08-31", limit, minOrder);
        String initialCartId = cartWithItem("1000.00");
        assertEquals(200, applyPromo(initialCartId, code).status());
        List<Reply> created = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            created.add(placeOrder(initialCartId));
        }
        Reply excess = placeOrder(initialCartId);
        Reply initialCartRead = client.get("/api/carts/" + initialCartId);
        String otherCartId = buildOtherCart(otherCartCase);
        Reply otherApply = applyPromo(otherCartId, code);
        Reply otherCheck = client.get("/api/carts/" + otherCartId + "/promo-check?code="
                + AcceptanceClient.encodeSegment(code));
        return new UsageExhaustionResult(created, excess, initialCartRead, otherApply, otherCheck);
    }

    List<Reply> concurrentUsageRace(int totalRequests, String code, int limit) {
        state.createPromoWithLimit(client, code, "PERCENT", "10", true,
                "2027-06-01", "2027-08-31", limit, "0.00");
        List<String> cartIds = new ArrayList<>();
        for (int i = 0; i < totalRequests; i++) {
            String cid = cartWithItem("1000.00");
            assertEquals(200, applyPromo(cid, code).status());
            cartIds.add(cid);
        }
        return runParallel(cartIds.stream().<java.util.concurrent.Callable<Reply>>map(cid -> () -> placeOrder(cid)).toList());
    }

    RefusalResult refusalCase(String caseName) {
        return switch (caseName) {
            case "промокод со сроком по 2027-08-31 на границе UTC 2027-08-31T21:00:00Z" ->
                    expiredOrder("EXP31", "2027-08-31", "2027-08-31T21:00:00Z", 10, false);
            case "промокод со сроком по 2028-02-29 на границе UTC 2028-02-29T21:00:00Z" ->
                    expiredOrder("EXPLEAP", "2028-02-29", "2028-02-29T21:00:00Z", 10, false);
            case "истёкший промокод с исчерпанным лимитом 1 (приоритет EXPIRED выше USAGE_LIMIT_REACHED)" ->
                    expiredOrder("EXPBOTH", "2027-08-31", "2027-08-31T21:00:00Z", 1, true);
            case "закреплённый промокод до даты начала действия по Москве (NOT_STARTED)" ->
                    notStartedOrder();
            case "оформление заказа для пустой корзины" -> emptyCartRefusal();
            case "оформление заказа для несуществующей корзины missing-cart" -> missingCartRefusal();
            default -> throw new IllegalArgumentException("Unknown refusal case: " + caseName);
        };
    }

    record UsageExhaustionResult(
            List<Reply> created, Reply excess, Reply initialCartRead, Reply otherApply, Reply otherCheck) {
    }

    record RefusalResult(Reply reply, String promoCode) {
    }

    private Reply createPromoApplyAndOrder(
            String code, String type, String value, String minOrder, String nonPromo, String promo) {
        state.createPromo(client, code, type, value, true, "2027-06-01", "2027-08-31", minOrder);
        String id = cartWithItem(nonPromo);
        if (promo != null) {
            state.addProduct(client, id, promo, true, 1);
        }
        assertEquals(200, applyPromo(id, code).status());
        return placeOrder(id);
    }

    private String buildOtherCart(String otherCartCase) {
        return switch (otherCartCase) {
            case "неакционный товар 1000.00" -> cartWithItem("1000.00");
            case "пустая корзина" -> state.createCart(client).json().get("id").asString();
            case "неакционный товар 500.00 ниже порога" -> cartWithItem("500.00");
            default -> throw new IllegalArgumentException("Unknown other cart case: " + otherCartCase);
        };
    }

    private RefusalResult expiredOrder(String code, String validTo, String expiryUtc, int limit, boolean useOnce) {
        state.createPromoWithLimit(client, code, "PERCENT", "10", true,
                "2027-06-01", validTo, limit, "0.00");
        String id = cartWithItem("1000.00");
        assertEquals(200, applyPromo(id, code).status());
        if (useOnce) {
            assertEquals(201, placeOrder(id).status());
        }
        clock.set(Instant.parse(expiryUtc));
        return new RefusalResult(placeOrder(id), code);
    }

    private RefusalResult notStartedOrder() {
        state.createPromo(client, "FUTURE10", "PERCENT", "10", true, "2027-07-01", "2027-08-31", "0.00");
        String id = cartWithItem("1000.00");
        assertEquals(200, applyPromo(id, "FUTURE10").status());
        clock.set(Instant.parse("2027-06-30T20:59:59Z"));
        return new RefusalResult(placeOrder(id), "FUTURE10");
    }

    private RefusalResult emptyCartRefusal() {
        state.createPromo(client, "TRACK10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
        String id = state.createCart(client).json().get("id").asString();
        return new RefusalResult(placeOrder(id), "TRACK10");
    }

    private RefusalResult missingCartRefusal() {
        state.createPromo(client, "TRACK10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
        return new RefusalResult(placeOrder("missing-cart"), "TRACK10");
    }

    private String cartWithItem(String price) {
        String id = state.createCart(client).json().get("id").asString();
        state.addProduct(client, id, price, false, 1);
        return id;
    }

    private Reply applyPromo(String cartId, String code) {
        return client.postJson("/api/carts/" + cartId + "/promo-code", Map.of("code", code));
    }

    private Reply placeOrder(String cartId) {
        return client.postJson("/api/orders", Map.of("cartId", cartId));
    }

    private Reply placeOrder(String cartId, String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cartId", cartId);
        body.put("idempotencyKey", key);
        return client.postJson("/api/orders", body);
    }

    private Reply placeOrderWithNullKey(String cartId) {
        return client.postRaw("/api/orders", "{\"cartId\":\"" + cartId + "\",\"idempotencyKey\":null}");
    }

    static List<Reply> runParallel(List<java.util.concurrent.Callable<Reply>> tasks) {
        CountDownLatch ready = new CountDownLatch(tasks.size());
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            List<Future<Reply>> futures = new ArrayList<>();
            for (java.util.concurrent.Callable<Reply> task : tasks) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return task.call();
                }));
            }
            ready.await();
            go.countDown();
            List<Reply> replies = new ArrayList<>();
            for (Future<Reply> future : futures) {
                replies.add(future.get());
            }
            return replies;
        } catch (Exception e) {
            throw new IllegalStateException("Concurrent acceptance requests failed", e);
        } finally {
            pool.shutdownNow();
        }
    }
}
