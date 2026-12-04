package com.example.checkout.domain;

import java.time.Instant;
import java.util.Optional;

/**
 * Доменная политика списания одного использования промокода при оформлении заказа.
 */
public final class PromoUsagePolicy {

    private PromoUsagePolicy() {
    }

    public static PromoUsageReservation reserve(
            String normalizedCode, Optional<PromoCode> current, Money eligibleSubtotal, Instant now) {
        PromoCheckResult check = PromoApplicabilityPolicy.evaluate(normalizedCode, current, eligibleSubtotal, now);
        if (check.reason().isPresent()) {
            return new PromoUsageReservation(Optional.empty(), check.reason());
        }
        PromoCode promo = current.orElseThrow();
        PromoCode incremented = new PromoCode(
                promo.code(),
                promo.value(),
                promo.validFrom(),
                promo.validTo(),
                promo.usageLimit(),
                promo.usedCount() + 1,
                promo.minOrderAmount(),
                promo.active());
        return new PromoUsageReservation(Optional.of(incremented), Optional.empty());
    }
}
