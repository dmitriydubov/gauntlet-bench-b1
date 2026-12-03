package com.example.checkout.acceptance;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Построение тел запросов для сценариев границ и валидации справочника промокодов.
 */
final class PromoCatalogFixtures {

    private static final BigDecimal KOPECK = new BigDecimal("0.01");

    private PromoCatalogFixtures() {
    }

    static Map<String, Object> validPromo(String code) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("type", "PERCENT");
        body.put("value", "10");
        body.put("validFrom", "2027-06-01");
        body.put("validTo", "2027-08-31");
        body.put("usageLimit", 10);
        body.put("minOrderAmount", "0");
        body.put("active", true);
        return body;
    }

    static BoundaryPair boundaryPair(String constraint, String boundary) {
        return switch (constraint) {
            case "минимальная длина кода" -> {
                int len = Integer.parseInt(boundary);
                yield new BoundaryPair(validPromo("A".repeat(len)), validPromo("B".repeat(len - 1)));
            }
            case "максимальная длина кода" -> {
                int len = Integer.parseInt(boundary);
                yield new BoundaryPair(validPromo("A".repeat(len)), validPromo("B".repeat(len + 1)));
            }
            case "минимальный процент скидки" -> {
                int val = Integer.parseInt(boundary);
                yield new BoundaryPair(withField("BND1", "value", Integer.toString(val)),
                        withField("BND2", "value", Integer.toString(val - 1)));
            }
            case "максимальный процент скидки" -> {
                int val = Integer.parseInt(boundary);
                yield new BoundaryPair(withField("BND1", "value", Integer.toString(val)),
                        withField("BND2", "value", Integer.toString(val + 1)));
            }
            case "минимальная фиксированная сумма" -> {
                BigDecimal val = new BigDecimal(boundary);
                Map<String, Object> at = fixedPromo("BND1", val.toPlainString());
                Map<String, Object> beyond = fixedPromo("BND2", val.subtract(KOPECK).toPlainString());
                yield new BoundaryPair(at, beyond);
            }
            case "минимальный лимит использований" -> {
                int val = Integer.parseInt(boundary);
                yield new BoundaryPair(withField("BND1", "usageLimit", val),
                        withField("BND2", "usageLimit", val - 1));
            }
            case "минимальная сумма заказа" -> {
                BigDecimal val = new BigDecimal(boundary);
                yield new BoundaryPair(withField("BND1", "minOrderAmount", val.toPlainString()),
                        withField("BND2", "minOrderAmount", val.subtract(KOPECK).toPlainString()));
            }
            default -> throw new IllegalArgumentException("Unknown boundary: " + constraint);
        };
    }

    static Map<String, Object> withField(String code, String field, Object value) {
        Map<String, Object> body = validPromo(code);
        body.put(field, value);
        return body;
    }

    static Map<String, Object> withoutField(String field) {
        Map<String, Object> body = validPromo("CODE1");
        body.remove(field);
        return body;
    }

    static Map<String, Object> fixedPromo(String code, String value) {
        Map<String, Object> body = validPromo(code);
        body.put("type", "FIXED");
        body.put("value", value);
        return body;
    }

    record BoundaryPair(Map<String, Object> atBoundary, Map<String, Object> beyondBoundary) {
    }
}
