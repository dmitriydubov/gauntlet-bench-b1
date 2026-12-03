package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PromoApplicabilityPolicyTest {

    private static final Product TEA = new Product("TEA-1", "Tea", Money.parse("500.00"), false);
    private static final Product CUP = new Product("CUP-1", "Cup", Money.parse("5000.00"), true);
    private static final Instant IN_RANGE = Instant.parse("2027-07-01T12:00:00Z");

    @Test
    void returnsUnknownCodeWhenPromoMissing() {
        Cart cart = new Cart("c1");
        PromoCheckResult result = PromoApplicabilityPolicy.evaluate("MISS", Optional.empty(), cart, IN_RANGE);
        assertEquals(new PromoCheckResult("MISS", Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE)), result);
    }

    @Test
    void returnsInactiveBeforeDateAndCartReasons() {
        PromoCode promo = promo(false, LocalDate.of(2027, 8, 1), LocalDate.of(2027, 8, 31), 1, 1, "1000.00");
        PromoCheckResult result = PromoApplicabilityPolicy.evaluate("OFF1", Optional.of(promo), new Cart("c1"),
                IN_RANGE);
        assertEquals(Optional.of(PromoInapplicabilityReason.INACTIVE), result.reason());
    }

    @Test
    void evaluatesMoscowDateBoundariesInclusively() {
        PromoCode promo = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 10, 0, "0.00");
        Cart cart = cartWithTea(1);

        assertEquals(Optional.of(PromoInapplicabilityReason.NOT_STARTED),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), cart,
                        Instant.parse("2027-05-31T20:59:59Z")).reason());
        assertEquals(Optional.empty(),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), cart,
                        Instant.parse("2027-05-31T21:00:00Z")).reason());
        assertEquals(Optional.empty(),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), cart,
                        Instant.parse("2027-08-31T20:59:59Z")).reason());
        assertEquals(Optional.of(PromoInapplicabilityReason.EXPIRED),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), cart,
                        Instant.parse("2027-08-31T21:00:00Z")).reason());
    }

    @Test
    void checksUsageLimitBetweenExpiryAndEligibleItems() {
        PromoCode expiredAndExhausted = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 6, 30), 2, 2, "0.00");
        assertEquals(Optional.of(PromoInapplicabilityReason.EXPIRED),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(expiredAndExhausted), new Cart("c1"), IN_RANGE)
                        .reason());

        PromoCode atLimit = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 2, 2, "1000.00");
        assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(atLimit), new Cart("c1"), IN_RANGE).reason());

        PromoCode aboveLimit = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 2, 3, "0.00");
        assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(aboveLimit), cartWithTea(2), IN_RANGE).reason());

        PromoCode belowLimit = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 2, 1, "0.00");
        assertEquals(Optional.empty(),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(belowLimit), cartWithTea(1), IN_RANGE).reason());
    }

    @Test
    void checksEligibleItemsAndMinOrderAmountBoundary() {
        PromoCode promo = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 10, 0, "1000.00");
        Cart promoOnly = new Cart("c1");
        promoOnly.add(CUP, 1);
        assertEquals(Optional.of(PromoInapplicabilityReason.NO_ELIGIBLE_ITEMS),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), promoOnly, IN_RANGE).reason());

        Cart belowMin = cartWithTea(1);
        belowMin.add(CUP, 1);
        assertEquals(Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), belowMin, IN_RANGE).reason());

        Cart exactMin = cartWithTea(2);
        assertEquals(Optional.empty(),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), exactMin, IN_RANGE).reason());
    }

    @Test
    void evaluatesDirectlyAgainstCapturedEligibleSubtotal() {
        PromoCode promo = promo(true, LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31), 10, 0, "500.00");
        assertEquals(Optional.of(PromoInapplicabilityReason.NO_ELIGIBLE_ITEMS),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), Money.ZERO, IN_RANGE).reason());
        assertEquals(Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), Money.parse("499.99"), IN_RANGE).reason());
        assertEquals(Optional.empty(),
                PromoApplicabilityPolicy.evaluate("S", Optional.of(promo), Money.parse("500.00"), IN_RANGE).reason());
    }

    private static Cart cartWithTea(int quantity) {
        Cart cart = new Cart("c1");
        cart.add(TEA, quantity);
        return cart;
    }

    private static PromoCode promo(
            boolean active, LocalDate from, LocalDate to, int limit, int used, String minOrder) {
        return new PromoCode("S", new PercentValue(10), from, to, limit, used, Money.parse(minOrder), active);
    }
}
