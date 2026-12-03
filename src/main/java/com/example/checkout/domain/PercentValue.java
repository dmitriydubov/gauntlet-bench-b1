package com.example.checkout.domain;

import java.math.BigDecimal;

/**
 * Процентная величина скидки (целое от 1 до 100).
 */
public final class PercentValue implements PromoValue {

    private static final int PERCENT_SCALE_SHIFT = 2;

    private final int percent;

    public PercentValue(int percent) {
        this.percent = percent;
    }

    public int percent() {
        return percent;
    }

    @Override
    public PromoCodeType type() {
        return PromoCodeType.PERCENT;
    }

    @Override
    public String format() {
        return Integer.toString(percent);
    }

    @Override
    public Money rawDiscount(Money eligibleSubtotal) {
        return Money.of(eligibleSubtotal.amount()
                .multiply(BigDecimal.valueOf(percent))
                .movePointLeft(PERCENT_SCALE_SHIFT));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PercentValue that && percent == that.percent;
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(percent);
    }

    @Override
    public String toString() {
        return format();
    }
}
