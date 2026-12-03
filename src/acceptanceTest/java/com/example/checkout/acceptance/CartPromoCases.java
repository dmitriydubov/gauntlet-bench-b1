package com.example.checkout.acceptance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.checkout.acceptance.AcceptanceClient.Reply;
import java.time.Instant;
import java.util.Map;

/**
 * Построение сценариев приёмки для применения, снятия, ограничений и отказов промокода в корзине.
 */
final class CartPromoCases {

    private final AcceptanceClient client;
    private final MutableClock clock;
    private final AcceptanceCartState state;

    CartPromoCases(AcceptanceClient client, MutableClock clock, AcceptanceCartState state) {
        this.client = client;
        this.clock = clock;
        this.state = state;
    }

    Reply prepareCartWithoutPromo(String caseName) {
        return switch (caseName) {
            case "создание пустой корзины" -> state.createCart(client);
            case "добавление акционного товара на 500.00" -> {
                String id = newCart();
                yield state.addProduct(client, id, "500.00", true, 1);
            }
            case "добавление двух штук неакционного товара по 500.00" -> {
                String id = newCart();
                yield state.addProduct(client, id, "500.00", false, 2);
            }
            case "добавление неакционного 1000.00 и акционного 500.00" -> {
                String id = newCart();
                state.addProduct(client, id, "1000.00", false, 1);
                yield state.addProduct(client, id, "500.00", true, 1);
            }
            default -> throw new IllegalArgumentException("Unknown cart setup case: " + caseName);
        };
    }

    Reply applyCappedCase(String caseName) {
        String id = newCart();
        return switch (caseName) {
            case "WELCOME (FIXED 500 и minOrderAmount 1000) на неакционной корзине 1000.00" ->
                    createFixedAndApply(id, "WELCOME", "500.00", "1000.00", "1000.00", null);
            case "HALF50 (PERCENT 50) на неакционной корзине 1000.00" ->
                    createPercentAndApply(id, "HALF50", "50", "1000.00", null);
            case "FIX500 (FIXED 500) на смешанной корзине 900.00 неакционных и 100.00 акционных" ->
                    createFixedAndApply(id, "FIX500", "500.00", "0.00", "900.00", "100.00");
            case "HALF50 (PERCENT 50) на смешанной корзине 900.00 неакционных и 100.00 акционных" ->
                    createPercentAndApply(id, "HALF50", "50", "900.00", "100.00");
            default -> applyCappedCasePartTwo(id, caseName);
        };
    }

    private Reply applyCappedCasePartTwo(String id, String caseName) {
        return switch (caseName) {
            case "FIX500 (FIXED 500) на смешанной корзине 200.00 неакционных и 800.00 акционных" ->
                    createFixedAndApply(id, "FIX500", "500.00", "0.00", "200.00", "800.00");
            case "FIX500 (FIXED 500) на неакционной корзине 10.05 (потолок 3.015 округляется до 3.02)" ->
                    createFixedAndApply(id, "FIX500", "500.00", "0.00", "10.05", null);
            case "FIX500 (FIXED 500) на неакционной корзине 10.15 (потолок 3.045 округляется до 3.04)" ->
                    createFixedAndApply(id, "FIX500", "500.00", "0.00", "10.15", null);
            case "HALF50 (PERCENT 50) на неакционной корзине 10.05 (потолок 3.015 округляется до 3.02)" ->
                    createPercentAndApply(id, "HALF50", "50", "10.05", null);
            case "HALF50 (PERCENT 50) на неакционной корзине 10.15 (потолок 3.045 округляется до 3.04)" ->
                    createPercentAndApply(id, "HALF50", "50", "10.15", null);
            default -> throw new IllegalArgumentException("Unknown capped case: " + caseName);
        };
    }

    Reply removePromoCase(String caseName) {
        String id = newCart();
        return switch (caseName) {
            case "непустая корзина 1000.00 с закреплённым промокодом SUMMER10" -> {
                activePromo("SUMMER10", "PERCENT", "10", "0.00");
                state.addProduct(client, id, "1000.00", false, 1);
                assertEquals(200, applyPromo(id, "SUMMER10").status());
                yield client.delete("/api/carts/" + id + "/promo-code");
            }
            case "смешанная корзина 1500.00 с истёкшим закреплённым промокодом" -> {
                activePromo("SUMMER10", "PERCENT", "10", "0.00");
                state.addProduct(client, id, "1000.00", false, 1);
                state.addProduct(client, id, "500.00", true, 1);
                assertEquals(200, applyPromo(id, "SUMMER10").status());
                clock.set(Instant.parse("2027-08-31T21:00:00Z"));
                yield client.delete("/api/carts/" + id + "/promo-code");
            }
            case "непустая корзина 1000.00 без промокода" -> {
                state.addProduct(client, id, "1000.00", false, 1);
                yield client.delete("/api/carts/" + id + "/promo-code");
            }
            case "пустая корзина без промокода" -> client.delete("/api/carts/" + id + "/promo-code");
            case "повторное снятие после удаления промокода на корзине 1000.00" -> {
                activePromo("SUMMER10", "PERCENT", "10", "0.00");
                state.addProduct(client, id, "1000.00", false, 1);
                assertEquals(200, applyPromo(id, "SUMMER10").status());
                assertEquals(200, client.delete("/api/carts/" + id + "/promo-code").status());
                yield client.delete("/api/carts/" + id + "/promo-code");
            }
            default -> throw new IllegalArgumentException("Unknown remove case: " + caseName);
        };
    }

    Reply refillWithPromoCase(String caseName) {
        String id = newCart();
        return switch (caseName) {
            case "SUMMER10 (PERCENT 10) на 1000.00 и добавлен неакционный товар 500.00" -> {
                assertEquals(200, createPercentAndApply(id, "SUMMER10", "10", "1000.00", null).status());
                yield state.addProduct(client, id, "500.00", false, 1);
            }
            case "SUMMER10 (PERCENT 10) на 1000.00 и добавлен акционный товар 500.00" -> {
                assertEquals(200, createPercentAndApply(id, "SUMMER10", "10", "1000.00", null).status());
                yield state.addProduct(client, id, "500.00", true, 1);
            }
            case "FIX500 (FIXED 500) на 1000.00 и добавлен акционный товар 500.00 (потолок 30 % вырос)" -> {
                assertEquals(200, createFixedAndApply(id, "FIX500", "500.00", "0.00", "1000.00", null).status());
                yield state.addProduct(client, id, "500.00", true, 1);
            }
            case "FIX500 (FIXED 500) на 200.00 и акционном 800.00 затем добавлен неакционный 1000.00" -> {
                assertEquals(200, createFixedAndApply(id, "FIX500", "500.00", "0.00", "200.00", "800.00").status());
                yield state.addProduct(client, id, "1000.00", false, 1);
            }
            default -> throw new IllegalArgumentException("Unknown refill case: " + caseName);
        };
    }

    private Reply createPercentAndApply(String id, String code, String value, String nonPromo, String promo) {
        activePromo(code, "PERCENT", value, "0.00");
        fillCart(id, nonPromo, promo);
        return applyPromo(id, code);
    }

    private Reply createFixedAndApply(
            String id, String code, String value, String minOrder, String nonPromo, String promo) {
        activePromo(code, "FIXED", value, minOrder);
        fillCart(id, nonPromo, promo);
        return applyPromo(id, code);
    }

    private void fillCart(String id, String nonPromo, String promo) {
        if (nonPromo != null) {
            state.addProduct(client, id, nonPromo, false, 1);
        }
        if (promo != null) {
            state.addProduct(client, id, promo, true, 1);
        }
    }

    private void activePromo(String code, String type, String value, String minOrder) {
        state.createPromo(client, code, type, value, true, "2027-06-01", "2027-08-31", minOrder);
    }

    private Reply applyPromo(String id, String code) {
        return client.postJson("/api/carts/" + id + "/promo-code", Map.of("code", code));
    }

    private String newCart() {
        return state.createCart(client).json().get("id").asString();
    }
}
