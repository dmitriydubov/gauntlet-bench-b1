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

    @Test
    void priceUsesEligibleSubtotalForApplicabilityAndBothSubtotalsForDiscount() {
        CartSnapshot mixedLow = new CartSnapshot("c2", List.of(), Money.parse("1500.00"), Money.parse("500.00"),
                Optional.empty());
        CartPricing withoutPromo = PromoDiscountPolicy.withoutPromo(mixedLow);
        assertEquals(mixedLow, withoutPromo.cart());
        assertEquals(Money.parse("1500.00"), withoutPromo.total());

        CartSnapshot mixedMin = new CartSnapshot("c2", List.of(), Money.parse("1500.00"), Money.parse("500.00"),
                Optional.of("MIN1000"));
        PromoCode min1000 = new PromoCode("MIN1000", new PercentValue(10), FROM, TO, 10, 0,
                Money.parse("1000.00"), true);
        CartPricing rejected = PromoDiscountPolicy.price(mixedMin, Optional.of(min1000), IN_RANGE);
        assertEquals(mixedMin, rejected.cart());
        assertEquals(Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET), rejected.promo().orElseThrow().reason());
        assertEquals(Money.ZERO, rejected.discount());
        assertEquals(Money.parse("1500.00"), rejected.total());

        CartPricing percentOnMixed = PromoDiscountPolicy.price(
                new CartSnapshot("c2", List.of(), Money.parse("1500.00"), Money.parse("500.00"), Optional.of("S10")),
                Optional.of(percentPromo("S10", 10, 10, 0)), IN_RANGE);
        assertEquals(Money.parse("50.00"), percentOnMixed.discount());
        assertEquals(Money.parse("1450.00"), percentOnMixed.total());

        CartPricing fixedCappedBySubtotal = PromoDiscountPolicy.price(
                new CartSnapshot("c2", List.of(), Money.parse("1500.00"), Money.parse("1000.00"), Optional.of("F500")),
                Optional.of(fixedPromo("F500", "500.00", 10, 0)), IN_RANGE);
        assertEquals(Money.parse("450.00"), fixedCappedBySubtotal.discount());
        assertEquals(Money.parse("1050.00"), fixedCappedBySubtotal.total());

        CartPricing fixedCappedByEligible = PromoDiscountPolicy.price(
                new CartSnapshot("c2", List.of(), Money.parse("1000.00"), Money.parse("200.00"), Optional.of("F500")),
                Optional.of(fixedPromo("F500", "500.00", 10, 0)), IN_RANGE);
        assertEquals(Money.parse("200.00"), fixedCappedByEligible.discount());
        assertEquals(Money.parse("800.00"), fixedCappedByEligible.total());
    }

    @Test
    void halfEvenCapBoundariesAndRawDiscountsHoldAtKopeckEdges() {
        Money ten05 = Money.parse("10.05");
        Money ten15 = Money.parse("10.15");
        assertEquals(Money.parse("3.01"), PromoDiscountPolicy.calculate(fixedPromo("F1", "3.01", 10, 0), ten05, ten05));
        assertEquals(Money.parse("3.02"), PromoDiscountPolicy.calculate(fixedPromo("F2", "3.02", 10, 0), ten05, ten05));
        assertEquals(Money.parse("3.02"), PromoDiscountPolicy.calculate(fixedPromo("F3", "3.03", 10, 0), ten05, ten05));
        assertEquals(Money.parse("3.02"), PromoDiscountPolicy.calculate(percentPromo("P50", 50, 10, 0), ten05, ten05));
        assertEquals(Money.parse("3.03"), PromoDiscountPolicy.calculate(fixedPromo("F4", "3.03", 10, 0), ten15, ten15));
        assertEquals(Money.parse("3.04"), PromoDiscountPolicy.calculate(fixedPromo("F5", "3.04", 10, 0), ten15, ten15));
        assertEquals(Money.parse("3.04"), PromoDiscountPolicy.calculate(fixedPromo("F6", "3.05", 10, 0), ten15, ten15));
        assertEquals(Money.parse("3.04"), PromoDiscountPolicy.calculate(percentPromo("P50", 50, 10, 0), ten15, ten15));

        assertEquals(Money.ZERO, new PercentValue(1).rawDiscount(Money.parse("0.50")));
        assertEquals(Money.parse("0.02"), new PercentValue(1).rawDiscount(Money.parse("1.50")));
        assertEquals(Money.parse("200.00"), new PercentValue(100).rawDiscount(Money.parse("200.00")));
        assertEquals(Money.parse("250.50"), new FixedValue(Money.parse("250.50")).rawDiscount(Money.parse("1000.00")));
        assertEquals(Money.parse("200.00"), new FixedValue(Money.parse("200.00")).rawDiscount(Money.parse("200.00")));
        assertEquals(Money.parse("200.00"), new FixedValue(Money.parse("500.00")).rawDiscount(Money.parse("200.00")));
    }

    @Test
    void priceApplicableComputesDiscountAndTotalFromPreEvaluatedCheck() {
        CartSnapshot snapshot = new CartSnapshot("c3", List.of(), Money.parse("1500.00"), Money.parse("1000.00"),
                Optional.of("FIX500"));
        PromoCheckResult check = new PromoCheckResult("FIX500", Optional.empty());
        CartPricing pricing = PromoDiscountPolicy.priceApplicable(snapshot, fixedPromo("FIX500", "500.00", 10, 0), check);
        assertEquals(snapshot, pricing.cart());
        assertEquals(Optional.of(check), pricing.promo());
        assertEquals(Money.parse("450.00"), pricing.discount());
        assertEquals(Money.parse("1050.00"), pricing.total());
    }

    private static PromoCode percentPromo(String code, int percent, int limit, int used) {
        return new PromoCode(code, new PercentValue(percent), FROM, TO, limit, used, Money.ZERO, true);
    }

    private static PromoCode fixedPromo(String code, String amount, int limit, int used) {
        return new PromoCode(code, new FixedValue(Money.parse(amount)), FROM, TO, limit, used, Money.ZERO, true);
    }
}
