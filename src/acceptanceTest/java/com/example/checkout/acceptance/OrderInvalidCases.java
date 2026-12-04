package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Генерация некорректных HTTP-запросов для POST /api/orders (статус 400 VALIDATION).
 */
final class OrderInvalidCases {

    private final AcceptanceClient client;
    private final AcceptanceCartState state;

    OrderInvalidCases(AcceptanceClient client, AcceptanceCartState state) {
        this.client = client;
        this.state = state;
    }

    Reply sendInvalid(String caseName) {
        return switch (caseName) {
            case "пустое тело запроса" -> client.postRaw("/api/orders", "");
            case "некорректный JSON в теле запроса" -> client.postRaw("/api/orders", "{broken");
            case "JSON-массив вместо объекта в теле запроса" -> client.postRaw("/api/orders", "[]");
            case "число 123 в поле cartId" -> client.postRaw("/api/orders", "{\"cartId\":123}");
            case "булево true в поле cartId" -> client.postRaw("/api/orders", "{\"cartId\":true}");
            case "число 123 в поле idempotencyKey" ->
                    client.postRaw("/api/orders", "{\"cartId\":\"" + nonEmptyCart() + "\",\"idempotencyKey\":123}");
            case "булево true в поле idempotencyKey" ->
                    client.postRaw("/api/orders", "{\"cartId\":\"" + nonEmptyCart() + "\",\"idempotencyKey\":true}");
            case "отсутствует поле cartId" -> client.postRaw("/api/orders", "{}");
            case "поле cartId равно null" -> client.postRaw("/api/orders", "{\"cartId\":null}");
            case "пустая строка в поле cartId" -> client.postJson("/api/orders", Map.of("cartId", ""));
            case "поле cartId из одних пробелов" -> client.postJson("/api/orders", Map.of("cartId", "   "));
            default -> sendInvalidPartTwo(caseName);
        };
    }

    private Reply sendInvalidPartTwo(String caseName) {
        return switch (caseName) {
            case "отсутствует cartId при занятом валидном idempotencyKey" -> {
                String existing = nonEmptyCart();
                assertEquals(201, post(existing, "busy-key").status());
                yield client.postJson("/api/orders", Map.of("idempotencyKey", "busy-key"));
            }
            case "неверный cartId и неверный idempotencyKey одновременно" -> post("   ", "");
            case "пустая строка в поле idempotencyKey" -> post(nonEmptyCart(), "");
            case "поле idempotencyKey из одних пробелов" -> post(nonEmptyCart(), "   ");
            case "ключ idempotencyKey длиной 65 символов" -> post(nonEmptyCart(), "a".repeat(65));
            case "ключ idempotencyKey длиной 65 символов с пробелами по краям" ->
                    post(nonEmptyCart(), " " + "a".repeat(63) + " ");
            case "пустой idempotencyKey для несуществующей корзины missing-cart" -> post("missing-cart", "");
            case "ключ idempotencyKey длиной 65 символов для пустой корзины" ->
                    post(state.createCart(client).json().get("id").asString(), "b".repeat(65));
            default -> throw new IllegalArgumentException("Unknown invalid order case: " + caseName);
        };
    }

    private String nonEmptyCart() {
        String id = state.createCart(client).json().get("id").asString();
        state.addProduct(client, id, "1000.00", false, 1);
        return id;
    }

    private Reply post(String cartId, String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("cartId", cartId);
        body.put("idempotencyKey", key);
        return client.postJson("/api/orders", body);
    }
}
