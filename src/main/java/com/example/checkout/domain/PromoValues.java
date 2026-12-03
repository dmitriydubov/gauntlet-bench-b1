package com.example.checkout.domain;

/**
 * Операции представления над {@link PromoValue}.
 */
public final class PromoValues {

    private PromoValues() {
    }

    public static PromoCodeType typeOf(PromoValue value) {
        if (value instanceof PercentValue) {
            return PromoCodeType.PERCENT;
        }
        return PromoCodeType.FIXED;
    }

    public static String format(PromoValue value) {
        if (value instanceof PercentValue percent) {
            return Integer.toString(percent.percent());
        }
        FixedValue fixed = (FixedValue) value;
        return fixed.amount().toString();
    }
}
