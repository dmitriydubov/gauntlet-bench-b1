package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PromoUsagePolicyTest {

    private static final Instant NOW = Instant.parse("2027-07-01T12:00:00Z");

    @Test
    void reservesAndIncrementsUsedCountWhenApplicable() {
        PromoCode promo = new PromoCode(
                "SUMMER10", new PercentValue(10), LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31),
                3, 1, Money.parse("500.00"), true);

        PromoUsageReservation result = PromoUsagePolicy.reserve(
                "SUMMER10", Optional.of(promo), Money.parse("500.00"), NOW);

        assertTrue(result.refusal().isEmpty());
        PromoCode reserved = result.reserved().orElseThrow();
        assertEquals("SUMMER10", reserved.code());
        assertEquals(promo.value(), reserved.value());
        assertEquals(promo.validFrom(), reserved.validFrom());
        assertEquals(promo.validTo(), reserved.validTo());
        assertEquals(3, reserved.usageLimit());
        assertEquals(2, reserved.usedCount());
        assertEquals(Money.parse("500.00"), reserved.minOrderAmount());
        assertTrue(reserved.active());
    }

    @Test
    void refusesWithoutReservationWhenInapplicable() {
        PromoUsageReservation unknown = PromoUsagePolicy.reserve(
                "MISS", Optional.empty(), Money.parse("1000.00"), NOW);
        assertTrue(unknown.reserved().isEmpty());
        assertEquals(Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE), unknown.refusal());

        PromoCode exhausted = new PromoCode(
                "LIMIT1", new FixedValue(Money.parse("100.00")), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 1, 1, Money.ZERO, true);
        PromoUsageReservation limitReached = PromoUsagePolicy.reserve(
                "LIMIT1", Optional.of(exhausted), Money.parse("1000.00"), NOW);
        assertTrue(limitReached.reserved().isEmpty());
        assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED), limitReached.refusal());

        PromoCode expiredExhausted = new PromoCode(
                "EXP1", new FixedValue(Money.parse("100.00")), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 1, 1, Money.ZERO, true);
        PromoUsageReservation expired = PromoUsagePolicy.reserve(
                "EXP1", Optional.of(expiredExhausted), Money.parse("1000.00"),
                Instant.parse("2027-08-31T21:00:00Z"));
        assertTrue(expired.reserved().isEmpty());
        assertEquals(Optional.of(PromoInapplicabilityReason.EXPIRED), expired.refusal());
    }
}
