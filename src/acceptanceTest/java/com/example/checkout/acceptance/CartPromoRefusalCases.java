package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.time.Instant;
import java.util.Map;

/**
 * Построение сценариев приёмки для отказов 422, 400 и 404 при управлении промокодом корзины.
 */
final class CartPromoRefusalCases {

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;

    CartPromoRefusalCases(AcceptanceClient client, MutableClock clock, AcceptanceCartState state) {
        this.client = client;
        this.clock = clock;
        this.state = state;
    }

    Reply inapplicableCase(String caseName) {
        String id = state.createCart(client).json().get("id").asString();
        return switch (caseName) {
            case "отсутствующий код MISSING10 при закреплённом SUMMER10 на корзине 1000.00" -> {
                attachSummer10(id, "1000.00");
                yield apply(id, "MISSING10");
            }
            case "неформатный короткий код ab на корзине 1000.00 без промокода" -> {
                state.addProduct(client, id, "1000.00", false, 1);
                yield apply(id, "ab");
            }
            case "неформатный код с дефисом ab-1 на корзине 1000.00 без промокода" -> {
                state.addProduct(client, id, "1000.00", false, 1);
                yield apply(id, "ab-1");
            }
            case "неактивный промокод до даты начала при закреплённом SUMMER10 на корзине 1000.00" -> {
                attachSummer10(id, "1000.00");
                state.createPromo(client, "OFF10", "PERCENT", "10", false, "2027-08-01", "2027-08-31", "0.00");
                yield apply(id, "OFF10");
            }
            case "активный промокод до даты начала при закреплённом SUMMER10 на корзине 1000.00" -> {
                attachSummer10(id, "1000.00");
                state.createPromo(client, "FUTURE10", "PERCENT", "10", true, "2027-08-01", "2027-08-31", "0.00");
                yield apply(id, "FUTURE10");
            }
            case "активный истёкший промокод при закреплённом SUMMER10 на корзине 1000.00" -> {
                attachSummer10(id, "1000.00");
                state.createPromo(client, "OLD10", "PERCENT", "10", true, "2027-05-01", "2027-05-31", "0.00");
                yield apply(id, "OLD10");
            }
            default -> inapplicableCasePartTwo(id, caseName);
        };
    }

    private Reply inapplicableCasePartTwo(String id, String caseName) {
        return switch (caseName) {
            case "активный истёкший промокод на корзине только из акционных товаров 500.00 без промокода" -> {
                state.addProduct(client, id, "500.00", true, 1);
                state.createPromo(client, "OLD10", "PERCENT", "10", true, "2027-05-01", "2027-05-31", "0.00");
                yield apply(id, "OLD10");
            }
            case "активный промокод с порогом 1000.00 на пустой корзине" -> {
                state.createPromo(client, "MIN1000", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "1000.00");
                yield apply(id, "MIN1000");
            }
            case "активный промокод с порогом 0.00 на корзине только из акционных товаров 500.00" -> {
                state.addProduct(client, id, "500.00", true, 1);
                state.createPromo(client, "PROMO0", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
                yield apply(id, "PROMO0");
            }
            case "активный промокод с порогом 1000.00 на смешанной корзине 999.99 и акционном 5000.00 при SUMMER10" -> {
                attachSummer10(id, "999.99");
                state.addProduct(client, id, "5000.00", true, 1);
                state.createPromo(client, "MIN1000", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "1000.00");
                yield apply(id, "MIN1000");
            }
            case "повторное применение уже закреплённого истёкшего SUMMER10 на корзине 1000.00" -> {
                attachSummer10(id, "1000.00");
                clock.set(Instant.parse("2027-08-31T21:00:00Z"));
                yield apply(id, "SUMMER10");
            }
            default -> throw new IllegalArgumentException("Unknown inapplicable case: " + caseName);
        };
    }

    private void attachSummer10(String id, String nonPromoPrice) {
        state.createPromo(client, "SUMMER10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
        state.addProduct(client, id, nonPromoPrice, false, 1);
        assertEquals(200, apply(id, "SUMMER10").status());
    }

    private Reply apply(String id, String code) {
        return client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", code));
    }

    Reply errorRequestCase(String caseName) {
        return switch (caseName) {
            case "POST promo-code существующей корзины без поля code" -> postRawExisting("{}");
            case "POST promo-code существующей корзины с code равным null" -> postRawExisting("{\"code\":null}");
            case "POST promo-code существующей корзины с пустой строкой code" -> postRawExisting("{\"code\":\"\"}");
            case "POST promo-code существующей корзины с code из одних пробелов" ->
                    postRawExisting("{\"code\":\"   \"}");
            case "POST promo-code несуществующей корзины missing-cart без поля code" ->
                    client.postRaw("/api/carts/missing-cart/promo-code", "{}");
            case "POST promo-code несуществующей корзины missing-cart с code равным null" ->
                    client.postRaw("/api/carts/missing-cart/promo-code", "{\"code\":null}");
            case "POST promo-code несуществующей корзины missing-cart с пустой строкой code" ->
                    client.postRaw("/api/carts/missing-cart/promo-code", "{\"code\":\"\"}");
            case "POST promo-code несуществующей корзины missing-cart с code из одних пробелов" ->
                    client.postRaw("/api/carts/missing-cart/promo-code", "{\"code\":\"   \"}");
            case "POST promo-code существующей корзины с пустым телом" -> postRawExisting("");
            case "POST promo-code существующей корзины с некорректным JSON" -> postRawExisting("{broken json");
            case "POST promo-code существующей корзины с числом 123 в поле code" -> postRawExisting("{\"code\":123}");
            case "POST promo-code существующей корзины с булевым true в поле code" ->
                    postRawExisting("{\"code\":true}");
            case "POST promo-code несуществующей корзины missing-cart с числом 123 в поле code" ->
                    client.postRaw("/api/carts/missing-cart/promo-code", "{\"code\":123}");
            case "POST promo-code несуществующей корзины missing-cart с существующим кодом SUMMER10" -> {
                state.createPromo(client, "SUMMER10", "PERCENT", "10", true, "2027-06-01", "2027-08-31", "0.00");
                yield apply("missing-cart", "SUMMER10");
            }
            case "POST promo-code несуществующей корзины missing-cart с отсутствующим кодом MISSING10" ->
                    apply("missing-cart", "MISSING10");
            case "DELETE promo-code несуществующей корзины missing-cart" ->
                    client.delete("/api/carts/missing-cart/promo-code");
            default -> throw new IllegalArgumentException("Unknown error request case: " + caseName);
        };
    }

    private Reply postRawExisting(String rawBody) {
        String id = state.createCart(client).json().get("id").asString();
        return client.postRaw("/api/carts/" + id + "/promo-code", rawBody);
    }
}
