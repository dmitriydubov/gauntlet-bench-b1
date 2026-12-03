package com.example.checkout.domain;

/**
 * Величина скидки промокода: процент или фиксированная сумма.
 */
public sealed interface PromoValue permits PercentValue, FixedValue {

    PromoCodeType type();

    String format();
}
