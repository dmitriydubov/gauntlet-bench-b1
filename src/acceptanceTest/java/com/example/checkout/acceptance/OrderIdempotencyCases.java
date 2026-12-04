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
 * Подготовка и выполнение сценариев идемпотентности, конфликтов 409, освобождения ключа и валидации 400.
 */
final class OrderIdempotencyCases {

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;

    OrderIdempotencyCases(AcceptanceClient client, MutableClock clock, AcceptanceCartState state) {
        this.client = client;
        this.clock = clock;
        this.state = state;
    }

    List<Reply> replayCase(String caseName) {
        int limit = "повтор заказа с промокодом SUMMER10 при usageLimit равном 1".equals(caseName) ? 1 : 100;
        state.createPromoWithLimit(client, "SUMMER10", "PERCENT", "10", true,
                "2027-06-01", "2027-08-31", limit, "0.00");
        String cartId = cartWithItem("1000.00");
        if ("заказ без промокода, затем добавление товара, применение SUMMER10 и повтор".equals(caseName)) {
            Reply first = place(cartId, "idem-replay");
            state.addProduct(client, cartId, "500.00", false, 1);
            assertEquals(200, applyPromo(cartId, "SUMMER10").status());
            return List.of(first, place(cartId, "idem-replay"));
        }
        assertEquals(200, applyPromo(cartId, "SUMMER10").status());
        Reply first = place(cartId, "idem-replay");
        mutateBeforeReplay(caseName, cartId);
        return List.of(first, place(cartId, "idem-replay"));
    }

    private void mutateBeforeReplay(String caseName, String cartId) {
        switch (caseName) {
            case "немедленный повтор заказа с промокодом SUMMER10",
                    "повтор заказа с промокодом SUMMER10 при usageLimit равном 1" -> { }
            case "повтор после истечения срока SUMMER10 на границе московских суток" ->
                    clock.set(Instant.parse("2027-08-31T21:00:00Z"));
            case "повтор после пополнения корзины новым товаром" ->
                    state.addProduct(client, cartId, "500.00", false, 1);
            case "повтор после снятия промокода SUMMER10 с корзины" ->
                    assertEquals(200, client.delete("/api/carts/" + cartId + "/promo-code").status());
            default -> throw new IllegalArgumentException("Unknown replay case: " + caseName);
        }
    }

    List<Reply> concurrentIdempotency(int totalRequests, String promoCode, int limit) {
        state.createPromoWithLimit(client, promoCode, "PERCENT", "10", true,
                "2027-06-01", "2027-08-31", limit, "0.00");
        String cartId = cartWithItem("1000.00");
        assertEquals(200, applyPromo(cartId, promoCode).status());
        List<java.util.concurrent.Callable<Reply>> tasks = new ArrayList<>();
        for (int i = 0; i < totalRequests; i++) {
            tasks.add(() -> place(cartId, "concurrent-idem-key"));
        }
        return runParallel(tasks);
    }

    KeyComparisonResult compareKeyCase(String caseName) {
        String cart1 = cartWithItem("1000.00");
        String cart2 = cartWithItem("1000.00");
        String[] pair = switch (caseName) {
            case "минимальная длина 1 символ («k») и точный повтор" -> new String[]{"k", "k"};
            case "максимальная длина 64 символа и точный повтор" ->
                    new String[]{"a".repeat(64), "a".repeat(64)};
            case "ключ « Key-1 » с пробелами по краям и точный повтор « Key-1 »" ->
                    new String[]{" Key-1 ", " Key-1 "};
            case "ключ длиной 64 символа с пробелами по краям и точный повтор" ->
                    new String[]{" " + "b".repeat(62) + " ", " " + "b".repeat(62) + " "};
            case "ключ « Key-1 » затем «Key-1» без пробелов по краям" -> new String[]{" Key-1 ", "Key-1"};
            case "ключ «Key-1» затем «key-1» в нижнем регистре" -> new String[]{"Key-1", "key-1"};
            default -> throw new IllegalArgumentException("Unknown key comparison case: " + caseName);
        };
        Reply first = place(cart1, pair[0]);
        Reply second = place(cart1, pair[1]);
        Reply conflict = place(cart2, pair[0]);
        return new KeyComparisonResult(first, second, conflict, pair[0]);
    }

    ConflictResult conflictCase(String key, String caseName) {
        state.createPromo(client, "SUMMER10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
        String cart1 = cartWithItem("1000.00");
        assertEquals(200, applyPromo(cart1, "SUMMER10").status());
        Reply first = place(cart1, key);
        assertEquals(201, first.status(), first.body());
        String otherCartId = switch (caseName) {
            case "другая непустая корзина с промокодом" -> {
                String id = cartWithItem("1000.00");
                assertEquals(200, applyPromo(id, "SUMMER10").status());
                yield id;
            }
            case "другая пустая корзина" -> state.createCart(client).json().get("id").asString();
            case "несуществующая корзина missing-cart" -> "missing-cart";
            default -> throw new IllegalArgumentException("Unknown conflict case: " + caseName);
        };
        return new ConflictResult(first.json(), place(otherCartId, key));
    }

    record KeyComparisonResult(Reply first, Reply second, Reply conflict, String exactKey) {
    }

    record ConflictResult(tools.jackson.databind.JsonNode originalOrder, Reply conflictReply) {
    }

    List<Reply> recoveryCase(String caseName) {
        String key = "retry-after-refusal";
        return switch (caseName) {
            case "первый запрос для missing-cart, затем повтор для существующей корзины" -> {
                Reply first = place("missing-cart", key);
                String validCart = cartWithItem("1000.00");
                yield List.of(first, place(validCart, key), place(validCart, key));
            }
            case "первый запрос для пустой корзины, затем добавление товара и повтор" -> {
                String id = state.createCart(client).json().get("id").asString();
                Reply first = place(id, key);
                state.addProduct(client, id, "1000.00", false, 1);
                yield List.of(first, place(id, key), place(id, key));
            }
            case "первый запрос с истёкшим промокодом, затем снятие промокода и повтор" -> {
                state.createPromo(client, "EXP10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
                String id = cartWithItem("1000.00");
                assertEquals(200, applyPromo(id, "EXP10").status());
                clock.set(Instant.parse("2027-08-31T21:00:00Z"));
                Reply first = place(id, key);
                assertEquals(200, client.delete("/api/carts/" + id + "/promo-code").status());
                yield List.of(first, place(id, key), place(id, key));
            }
            case "первый запрос с исчерпанным промокодом, затем замена промокода и повтор" -> {
                state.createPromoWithLimit(client, "LIM1", "PERCENT", "10", true,
                        "2027-06-01", "2027-08-31", 1, "0.00");
                state.createPromo(client, "FRESH10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
                String id = cartWithItem("1000.00");
                assertEquals(200, applyPromo(id, "LIM1").status());
                assertEquals(201, client.postJson("/api/orders", Map.of("cartId", id)).status());
                Reply first = place(id, key);
                assertEquals(200, applyPromo(id, "FRESH10").status());
                yield List.of(first, place(id, key), place(id, key));
            }
            default -> throw new IllegalArgumentException("Unknown recovery case: " + caseName);
        };
    }

    private String cartWithItem(String price) {
        String id = state.createCart(client).json().get("id").asString();
        state.addProduct(client, id, price, false, 1);
        return id;
    }

    private Reply applyPromo(String cartId, String code) {
        return client.postJson("/api/carts/" + cartId + "/promo-code", Map.of("code", code));
    }

    private Reply place(String cartId, String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cartId", cartId);
        body.put("idempotencyKey", key);
        return client.postJson("/api/orders", body);
    }

    private static List<Reply> runParallel(List<java.util.concurrent.Callable<Reply>> tasks) {
        return OrderPromoCases.runParallel(tasks);
    }
}
