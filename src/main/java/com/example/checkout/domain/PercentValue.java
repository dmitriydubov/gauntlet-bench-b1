package com.example.checkout.domain;

/**
 * Процентная величина скидки (целое от 1 до 100).
 */
public record PercentValue(int percent) implements PromoValue {
}
