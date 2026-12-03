package com.example.checkout.domain;

/**
 * Процентная величина скидки (целое от 1 до 100).
 */
public final class PercentValue implements PromoValue {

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
