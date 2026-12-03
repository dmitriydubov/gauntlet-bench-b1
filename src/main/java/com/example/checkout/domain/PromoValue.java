package com.example.checkout.domain;

/**
 * Величина скидки промокода: процент или фиксированная сумма.
 */
public sealed interface PromoValue permits PercentValue, FixedValue {

    PromoCodeType type();

    String format();

    /**
     * Предварительная скидка до применения общего потолка 30 % от суммы корзины.
     */
    Money rawDiscount(Money eligibleSubtotal);
}
