package com.example.checkout.domain;

import java.util.Optional;

/**
 * Результат попытки списания одного использования промокода при оформлении заказа.
 */
public record PromoUsageReservation(
        Optional<PromoCode> reserved,
        Optional<PromoInapplicabilityReason> refusal) {
}
