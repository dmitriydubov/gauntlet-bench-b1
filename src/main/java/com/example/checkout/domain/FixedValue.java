package com.example.checkout.domain;

/**
 * Фиксированная величина скидки в рублях и копейках.
 */
public record FixedValue(Money amount) implements PromoValue {
}
