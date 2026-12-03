package com.example.checkout.domain;

import java.util.Objects;

/**
 * Фиксированная величина скидки в рублях и копейках.
 */
public final class FixedValue implements PromoValue {

    private final Money amount;

    public FixedValue(Money amount) {
        this.amount = Objects.requireNonNull(amount, "amount");
    }

    public Money amount() {
        return amount;
    }

    @Override
    public PromoCodeType type() {
        return PromoCodeType.FIXED;
    }

    @Override
    public String format() {
        return amount.toString();
    }

    @Override
    public Money rawDiscount(Money eligibleSubtotal) {
        return Money.of(amount.amount().min(eligibleSubtotal.amount()));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FixedValue that && amount.equals(that.amount);
    }

    @Override
    public int hashCode() {
        return amount.hashCode();
    }

    @Override
    public String toString() {
        return format();
    }
}
