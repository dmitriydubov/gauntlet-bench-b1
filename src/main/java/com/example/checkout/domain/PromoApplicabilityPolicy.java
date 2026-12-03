package com.example.checkout.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * Проверка применимости промокода к корзине с фиксированным порядком причин и датами по {@code Europe/Moscow}.
 */
public final class PromoApplicabilityPolicy {

    public static final ZoneId MOSCOW_ZONE = ZoneId.of("Europe/Moscow");

    private PromoApplicabilityPolicy() {
    }

    public static PromoCheckResult evaluate(
            String normalizedCode, Optional<PromoCode> promo, Cart cart, Instant now) {
        return evaluate(normalizedCode, promo, cart.eligibleSubtotal(), now);
    }

    public static PromoCheckResult evaluate(
            String normalizedCode, Optional<PromoCode> promo, Money eligibleSubtotal, Instant now) {
        if (promo.isEmpty()) {
            return new PromoCheckResult(normalizedCode, Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE));
        }
        PromoCode found = promo.get();
        LocalDate moscowToday = now.atZone(MOSCOW_ZONE).toLocalDate();
        Optional<PromoInapplicabilityReason> reason = checkPromoState(found, moscowToday)
                .or(() -> checkCartEligibility(found, eligibleSubtotal));
        return new PromoCheckResult(normalizedCode, reason);
    }

    private static Optional<PromoInapplicabilityReason> checkPromoState(PromoCode promo, LocalDate today) {
        if (!promo.active()) {
            return Optional.of(PromoInapplicabilityReason.INACTIVE);
        }
        if (today.isBefore(promo.validFrom())) {
            return Optional.of(PromoInapplicabilityReason.NOT_STARTED);
        }
        return checkExpiryAndLimit(promo, today);
    }

    private static Optional<PromoInapplicabilityReason> checkExpiryAndLimit(PromoCode promo, LocalDate today) {
        if (today.isAfter(promo.validTo())) {
            return Optional.of(PromoInapplicabilityReason.EXPIRED);
        }
        if (promo.usedCount() >= promo.usageLimit()) {
            return Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED);
        }
        return Optional.empty();
    }

    private static Optional<PromoInapplicabilityReason> checkCartEligibility(
            PromoCode promo, Money eligibleSubtotal) {
        if (!eligibleSubtotal.isPositive()) {
            return Optional.of(PromoInapplicabilityReason.NO_ELIGIBLE_ITEMS);
        }
        if (eligibleSubtotal.compareTo(promo.minOrderAmount()) < 0) {
            return Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET);
        }
        return Optional.empty();
    }
}
