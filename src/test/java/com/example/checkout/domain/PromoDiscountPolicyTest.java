package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PromoDiscountPolicyTest {

    private static final Instant IN_RANGE = Instant.parse("2027-07-01T12:00:00Z");
    private static final LocalDate FROM = LocalDate.of(2027, 6, 1);
    private static final LocalDate TO = LocalDate.of(2027, 8, 31);

    @Test
    void percentDiscountUsesHalfEvenRoundingOnEligibleSubtotal() {
        PromoCode tenPercent = percentPromo("SUMMER10", 10, 10, 0);
        assertEquals(Money.parse("10.02"),
                PromoDiscountPolicy.calculate(tenPercent, Money.parse("100.25"), Money.parse("100.25")));
        assertEquals(Money.parse("10.04"),
                PromoDiscountPolicy.calculate(tenPercent, Money.parse("100.35"), Money.parse("100.35")));
        assertEquals(Money.parse("100.00"),
                PromoDiscountPolicy.calculate(tenPercent, Money.parse("1500.00"), Money.parse("1000.00")));
        assertEquals(Money.parse("100.00"),
                PromoDiscountPolicy.calculate(percentPromo("HALF50", 50, 10, 0),
                        Money.parse("1000.00"), Money.parse("200.00")));
    }

    @Test
    void fixedAndPercentRespectEligibleSubtotalAndThirtyPercentHalfEvenCap() {
        PromoCode fixed500 = fixedPromo("WELCOME", "500.00", 10, 0);
        assertEquals(Money.parse("200.00"),
                PromoDiscountPolicy.calculate(fixed500, Money.parse("1000.00"), Money.parse("200.00")));
        assertEquals(Money.parse("300.00"),
                PromoDiscountPolicy.calculate(fixed500, Money.parse("1000.00"), Money.parse("900.00")));
        assertEquals(Money.parse("300.00"),
                PromoDiscountPolicy.calculate(fixed500, Money.parse("1000.00"), Money.parse("1000.00")));
        assertEquals(Money.parse("300.00"),
                PromoDiscountPolicy.calculate(percentPromo("HALF50", 50, 10, 0),
                        Money.parse("1000.00"), Money.parse("1000.00")));
        assertEquals(Money.parse("3.02"),
                PromoDiscountPolicy.calculate(fixed500, Money.parse("10.05"), Money.parse("10.05")));
        assertEquals(Money.parse("3.04"),
                PromoDiscountPolicy.calculate(fixed500, Money.parse("10.15"), Money.parse("10.15")));
    }

    @Test
    void capBoundaryAtBelowAndAboveThirtyPercentAndEqualEligible() {
        assertEquals(Money.parse("299.99"), PromoDiscountPolicy.calculate(
                fixedPromo("F1", "299.99", 10, 0), Money.parse("1000.00"), Money.parse("900.00")));
        assertEquals(Money.parse("300.00"), PromoDiscountPolicy.calculate(
                fixedPromo("F2", "300.00", 10, 0), Money.parse("1000.00"), Money.parse("900.00")));
        assertEquals(Money.parse("300.00"), PromoDiscountPolicy.calculate(
                fixedPromo("F3", "300.01", 10, 0), Money.parse("1000.00"), Money.parse("900.00")));
        assertEquals(Money.parse("200.00"), PromoDiscountPolicy.calculate(
                fixedPromo("F4", "200.00", 10, 0), Money.parse("1000.00"), Money.parse("200.00")));
        assertEquals(Money.parse("300.00"), PromoDiscountPolicy.calculate(
                percentPromo("P30", 30, 10, 0), Money.parse("1000.00"), Money.parse("1000.00")));
    }

    @Test
    void priceComputesDiscountWhenApplicableAndZeroWhenAbsentOrInapplicable() {
        CartSnapshot noPromo = new CartSnapshot("c1", List.of(), Money.parse("1000.00"), Money.parse("1000.00"),
                Optional.empty());
        CartPricing unpriced = PromoDiscountPolicy.price(noPromo, Optional.empty(), IN_RANGE);
        assertEquals(Optional.empty(), unpriced.promo());
        assertEquals(Money.ZERO, unpriced.discount());
        assertEquals(Money.parse("1000.00"), unpriced.total());

        CartSnapshot withPromo = new CartSnapshot("c1", List.of(), Money.parse("1000.00"), Money.parse("1000.00"),
                Optional.of("SUMMER10"));
        PromoCode active = percentPromo("SUMMER10", 10, 2, 1);
        CartPricing applied = PromoDiscountPolicy.price(withPromo, Optional.of(active), IN_RANGE);
        assertEquals(Optional.of(new PromoCheckResult("SUMMER10", Optional.empty())), applied.promo());
        assertEquals(Money.parse("100.00"), applied.discount());
        assertEquals(Money.parse("900.00"), applied.total());

        PromoCode exhausted = percentPromo("SUMMER10", 10, 2, 2);
        CartPricing exhaustedPricing = PromoDiscountPolicy.price(withPromo, Optional.of(exhausted), IN_RANGE);
        assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED),
                exhaustedPricing.promo().orElseThrow().reason());
        assertEquals(Money.ZERO, exhaustedPricing.discount());
        assertEquals(Money.parse("1000.00"), exhaustedPricing.total());

        CartPricing missingPricing = PromoDiscountPolicy.price(withPromo, Optional.empty(), IN_RANGE);
        assertTrue(missingPricing.promo().isPresent());
        assertEquals(Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE), missingPricing.promo().get().reason());
        assertEquals(Money.ZERO, missingPricing.discount());
        assertEquals(Money.parse("1000.00"), missingPricing.total());
    }

    private static PromoCode percentPromo(String code, int percent, int limit, int used) {
        return new PromoCode(code, new PercentValue(percent), FROM, TO, limit, used, Money.ZERO, true);
    }

    private static PromoCode fixedPromo(String code, String amount, int limit, int used) {
        return new PromoCode(code, new FixedValue(Money.parse(amount)), FROM, TO, limit, used, Money.ZERO, true);
    }
}
