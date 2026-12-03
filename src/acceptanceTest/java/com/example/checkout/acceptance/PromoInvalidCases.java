package com.example.checkout.acceptance;

import java.util.Map;

/**
 * Построение тел запросов для 34 невалидных случаев создания промокода (битый JSON обрабатывается отдельно).
 */
final class PromoInvalidCases {

    private PromoInvalidCases() {
    }

    static Map<String, Object> invalidPayload(String caseName) {
        return switch (caseName) {
            case "код с дефисом (AB-12)" -> PromoCatalogFixtures.validPromo("AB-12");
            case "код с пробелом внутри (AB 12)" -> PromoCatalogFixtures.validPromo("AB 12");
            case "код с кириллицей (ЛЕТО10)" -> PromoCatalogFixtures.validPromo("ЛЕТО10");
            case "код из одних пробелов" -> PromoCatalogFixtures.validPromo("   ");
            case "поле code отсутствует" -> PromoCatalogFixtures.withoutField("code");
            case "поле type отсутствует" -> PromoCatalogFixtures.withoutField("type");
            case "неизвестный тип промокода (BONUS)" -> PromoCatalogFixtures.withField("CODE1", "type", "BONUS");
            case "тип промокода в нижнем регистре (percent)" ->
                    PromoCatalogFixtures.withField("CODE1", "type", "percent");
            case "поле value отсутствует" -> PromoCatalogFixtures.withoutField("value");
            case "пустая строка в value" -> PromoCatalogFixtures.withField("CODE1", "value", "");
            case "дробное значение для PERCENT (10.5)" -> PromoCatalogFixtures.withField("CODE1", "value", "10.5");
            case "отрицательное значение для PERCENT (-10)" -> PromoCatalogFixtures.withField("CODE1", "value", "-10");
            case "нечисловое значение для PERCENT (abc)" -> PromoCatalogFixtures.withField("CODE1", "value", "abc");
            case "три знака после точки для FIXED (10.005)" -> PromoCatalogFixtures.fixedPromo("CODE1", "10.005");
            case "отрицательное значение для FIXED (-10.00)" -> PromoCatalogFixtures.fixedPromo("CODE1", "-10.00");
            case "нечисловое значение для FIXED (abc)" -> PromoCatalogFixtures.fixedPromo("CODE1", "abc");
            case "поле validFrom отсутствует" -> PromoCatalogFixtures.withoutField("validFrom");
            case "неверный формат даты validFrom (01.06.2027)" ->
                    PromoCatalogFixtures.withField("CODE1", "validFrom", "01.06.2027");
            case "дата validFrom без ведущего нуля (2027-6-1)" ->
                    PromoCatalogFixtures.withField("CODE1", "validFrom", "2027-6-1");
            case "несуществующая дата validFrom (2027-02-29)" ->
                    PromoCatalogFixtures.withField("CODE1", "validFrom", "2027-02-29");
            case "поле validTo отсутствует" -> PromoCatalogFixtures.withoutField("validTo");
            case "неверный формат даты validTo (31.08.2027)" ->
                    PromoCatalogFixtures.withField("CODE1", "validTo", "31.08.2027");
            case "несуществующая дата validTo (2027-04-31)" ->
                    PromoCatalogFixtures.withField("CODE1", "validTo", "2027-04-31");
            case "поле usageLimit отсутствует" -> PromoCatalogFixtures.withoutField("usageLimit");
            case "отрицательное значение usageLimit (-5)" -> PromoCatalogFixtures.withField("CODE1", "usageLimit", -5);
            case "три знака после точки в minOrderAmount (10.005)" ->
                    PromoCatalogFixtures.withField("CODE1", "minOrderAmount", "10.005");
            case "пустая строка в minOrderAmount" -> PromoCatalogFixtures.withField("CODE1", "minOrderAmount", "");
            case "нечисловое значение в minOrderAmount (abc)" ->
                    PromoCatalogFixtures.withField("CODE1", "minOrderAmount", "abc");
            default -> pairPayload(caseName);
        };
    }

    private static Map<String, Object> pairPayload(String caseName) {
        return switch (caseName) {
            case "неверны code и type одновременно" -> {
                Map<String, Object> body = PromoCatalogFixtures.validPromo("AB-1");
                body.put("type", "BONUS");
                yield body;
            }
            case "неверны type и value одновременно" -> {
                Map<String, Object> body = PromoCatalogFixtures.withField("CODE1", "type", "BONUS");
                body.put("value", "0");
                yield body;
            }
            case "неверны value и validFrom одновременно" -> {
                Map<String, Object> body = PromoCatalogFixtures.withField("CODE1", "value", "0");
                body.put("validFrom", "bad-date");
                yield body;
            }
            case "неверны validFrom и validTo одновременно" -> {
                Map<String, Object> body = PromoCatalogFixtures.withField("CODE1", "validFrom", "bad-date");
                body.put("validTo", "bad-date");
                yield body;
            }
            case "дата validTo раньше validFrom и неверный usageLimit" -> {
                Map<String, Object> body = PromoCatalogFixtures.withField("CODE1", "validTo", "2027-05-01");
                body.put("usageLimit", 0);
                yield body;
            }
            case "неверны usageLimit и minOrderAmount одновременно" -> {
                Map<String, Object> body = PromoCatalogFixtures.withField("CODE1", "usageLimit", 0);
                body.put("minOrderAmount", "-1");
                yield body;
            }
            default -> throw new IllegalArgumentException("Unknown invalid case: " + caseName);
        };
    }
}
