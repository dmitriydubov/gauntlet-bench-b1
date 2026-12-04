package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CartTest {

    private static final Product TEA = new Product("TEA-1", "Tea", Money.parse("120.50"), false);
    private static final Product CUP = new Product("CUP-1", "Cup", Money.parse("300"), true);

    @Test
    void aNewCartIsEmpty() {
        Cart cart = new Cart("c1");
        assertEquals("c1", cart.id());
        assertTrue(cart.isEmpty());
        assertEquals(Money.ZERO, cart.subtotal());
        assertEquals(List.of(), cart.lines());
    }

    @Test
    void theSameProductAgainAddsToItsLine() {
        Cart cart = new Cart("c1");
        cart.add(TEA, 2);
        cart.add(CUP, 1);
        cart.add(TEA, 3);
        assertFalse(cart.isEmpty());
        assertEquals(List.of(new CartLine(TEA, 5), new CartLine(CUP, 1)), cart.lines());
        assertEquals(Money.parse("902.50"), cart.subtotal());
        assertEquals(Money.parse("602.50"), cart.eligibleSubtotal());
    }

    @Test
    void eligibleSubtotalExcludesPromotionalProducts() {
        Cart cart = new Cart("c1");
        assertEquals(Money.ZERO, cart.eligibleSubtotal());
        cart.add(CUP, 2);
        assertEquals(Money.ZERO, cart.eligibleSubtotal());
        cart.add(TEA, 1);
        assertEquals(Money.parse("120.50"), cart.eligibleSubtotal());
    }

    @Test
    void theLinesCannotBeChangedFromOutside() {
        Cart cart = new Cart("c1");
        cart.add(TEA, 1);
        assertThrows(UnsupportedOperationException.class, () -> cart.lines().clear());
    }

    @Test
    void aLineCostsPriceTimesQuantity() {
        assertEquals(Money.parse("361.50"), new CartLine(TEA, 3).total());
    }

    @Test
    void anOrderKeepsItsOwnCopyOfTheLines() {
        List<CartLine> lines = new java.util.ArrayList<>(List.of(new CartLine(TEA, 1)));
        Order order = new Order("o1", "c1", lines, Money.parse("120.50"),
                java.util.Optional.of("SUMMER10"), Money.parse("12.05"), Money.parse("108.45"),
                java.time.Instant.parse("2027-01-01T00:00:00Z"));
        lines.clear();
        assertEquals(1, order.lines().size());
        assertEquals(java.util.Optional.of("SUMMER10"), order.promoCode());
        assertEquals(Money.parse("12.05"), order.discount());
        assertEquals(Money.parse("108.45"), order.total());
    }

    @Test
    void concurrentAddsAndReadsStayConsistent() throws Exception {
        Cart cart = new Cart("c1");
        int iterations = 100;
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<?> writer = pool.submit(() -> {
                await(start);
                for (int i = 0; i < iterations; i++) {
                    cart.add(new Product("SKU-" + i, "Item", Money.parse("1.00"), i % 2 == 0), 1);
                }
            });
            java.util.concurrent.Future<?> reader = pool.submit(() -> {
                await(start);
                for (int i = 0; i < iterations; i++) {
                    cart.eligibleSubtotal();
                    cart.subtotal();
                    cart.lines();
                    cart.isEmpty();
                }
            });
            start.countDown();
            writer.get();
            reader.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(iterations, cart.lines().size());
        assertEquals(Money.parse("50.00"), cart.eligibleSubtotal());
        assertEquals(Money.parse("100.00"), cart.subtotal());
    }

    @Test
    void promoCodeAttachReplaceRemoveAndSnapshotStayConsistent() {
        Cart cart = new Cart("c1");
        cart.add(TEA, 2);
        cart.add(CUP, 1);
        assertEquals(java.util.Optional.empty(), cart.promoCode());
        CartSnapshot initial = cart.snapshot();
        assertEquals("c1", initial.id());
        assertEquals(2, initial.lines().size());
        assertEquals(Money.parse("541.00"), initial.subtotal());
        assertEquals(Money.parse("241.00"), initial.eligibleSubtotal());
        assertEquals(java.util.Optional.empty(), initial.promoCode());

        cart.restorePromoCode("SUMMER10");
        assertEquals(java.util.Optional.of("SUMMER10"), cart.snapshot().promoCode());
        assertEquals(java.util.Optional.of("SUMMER10"), cart.promoCode());

        cart.restorePromoCode("FIX200");
        assertEquals(java.util.Optional.of("FIX200"), cart.snapshot().promoCode());
        assertEquals(java.util.Optional.of("FIX200"), cart.promoCode());

        CartSnapshot removed = cart.removePromoCode();
        assertEquals(java.util.Optional.empty(), removed.promoCode());
        assertEquals(java.util.Optional.empty(), cart.promoCode());
        assertEquals(java.util.Optional.empty(), cart.removePromoCode().promoCode());

        assertThrows(NullPointerException.class, () -> cart.restorePromoCode(null));
        assertThrows(IllegalArgumentException.class, () -> cart.restorePromoCode("   "));
    }

    @Test
    void snapshotIsImmutableAndInvalidPromoLeavesExistingCodeUnchanged() {
        Cart cart = new Cart("c1");
        cart.add(TEA, 2);
        cart.add(CUP, 1);
        CartSnapshot initial = cart.snapshot();
        assertThrows(UnsupportedOperationException.class, () -> initial.lines().clear());

        cart.restorePromoCode("SUMMER10");
        CartSnapshot applied = cart.snapshot();
        assertEquals("c1", applied.id());
        assertEquals(2, applied.lines().size());
        assertEquals(Money.parse("541.00"), applied.subtotal());
        assertEquals(Money.parse("241.00"), applied.eligibleSubtotal());
        assertEquals(java.util.Optional.of("SUMMER10"), applied.promoCode());

        cart.add(TEA, 1);
        assertEquals(Money.parse("541.00"), initial.subtotal());
        assertEquals(java.util.Optional.empty(), initial.promoCode());

        assertThrows(NullPointerException.class, () -> cart.restorePromoCode(null));
        assertThrows(IllegalArgumentException.class, () -> cart.restorePromoCode(""));
        assertThrows(IllegalArgumentException.class, () -> cart.restorePromoCode("   "));
        assertEquals(java.util.Optional.of("SUMMER10"), cart.promoCode());

        CartSnapshot removed = cart.removePromoCode();
        assertEquals("c1", removed.id());
        assertEquals(Money.parse("661.50"), removed.subtotal());
        assertEquals(Money.parse("361.50"), removed.eligibleSubtotal());
        assertEquals(java.util.Optional.empty(), removed.promoCode());
    }

    @Test
    void concurrentMutationsAndSnapshotsPreserveLineTotalsInvariant() throws Exception {
        Cart cart = new Cart("c1");
        int iterations = 100;
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(3);
        try {
            java.util.concurrent.Future<?> items = pool.submit(() -> {
                await(start);
                for (int i = 0; i < iterations; i++) {
                    cart.add(new Product("S-" + i, "Item", Money.parse("2.00"), i % 2 == 0), 1);
                }
            });
            java.util.concurrent.Future<?> promos = pool.submit(() -> {
                await(start);
                for (int i = 0; i < iterations; i++) {
                    if (i % 2 == 0) {
                        cart.restorePromoCode("CODE" + i);
                    } else {
                        cart.removePromoCode();
                    }
                }
            });
            java.util.concurrent.Future<?> snapshots = pool.submit(() -> {
                await(start);
                for (int i = 0; i < iterations; i++) {
                    CartSnapshot snap = cart.snapshot();
                    Money expectedSub = snap.lines().stream().map(CartLine::total).reduce(Money.ZERO, Money::plus);
                    Money expectedElig = snap.lines().stream().filter(l -> !l.product().promotional())
                            .map(CartLine::total).reduce(Money.ZERO, Money::plus);
                    assertEquals(expectedSub, snap.subtotal());
                    assertEquals(expectedElig, snap.eligibleSubtotal());
                    assertTrue(snap.subtotal().compareTo(snap.eligibleSubtotal()) >= 0);
                }
            });
            start.countDown();
            items.get();
            promos.get();
            snapshots.get();
        } finally {
            pool.shutdownNow();
        }
        assertEquals(iterations, cart.snapshot().lines().size());
    }

    @Test
    void cartSnapshotCopiesMutableLinesAndRejectsExternalMutation() {
        List<CartLine> mutable = new java.util.ArrayList<>(List.of(new CartLine(TEA, 1)));
        CartSnapshot snapshot = new CartSnapshot("c1", mutable, Money.parse("120.50"), Money.parse("120.50"),
                java.util.Optional.empty());
        mutable.clear();
        assertEquals(1, snapshot.lines().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.lines().add(new CartLine(CUP, 1)));
    }

    @Test
    void applyPromoIfApplicableMutatesOnlyWhenApplicableAndAtomicallyUnderConcurrency() throws Exception {
        java.time.Instant now = java.time.Instant.parse("2027-07-01T12:00:00Z");
        PromoCode min200 = new PromoCode("MIN200", new PercentValue(10), java.time.LocalDate.of(2027, 6, 1),
                java.time.LocalDate.of(2027, 8, 31), 10, 0, Money.parse("200.00"), true);
        Cart cart = new Cart("c1");
        cart.add(TEA, 1);
        cart.restorePromoCode("OLD10");

        assertThrows(NullPointerException.class, () -> cart.applyPromoIfApplicable(null, java.util.Optional.of(min200), now));
        assertThrows(IllegalArgumentException.class, () -> cart.applyPromoIfApplicable("  ", java.util.Optional.of(min200), now));
        assertEquals(java.util.Optional.of("OLD10"), cart.promoCode());

        PromoApplicationResult refused = cart.applyPromoIfApplicable("MIN200", java.util.Optional.of(min200), now);
        assertEquals(java.util.Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET), refused.check().reason());
        assertTrue(refused.pricing().isEmpty());
        assertEquals(java.util.Optional.of("OLD10"), cart.promoCode());

        cart.add(TEA, 1);
        cart.add(CUP, 1);
        PromoApplicationResult ok = cart.applyPromoIfApplicable("MIN200", java.util.Optional.of(min200), now);
        assertTrue(ok.check().reason().isEmpty());
        CartPricing pricing = ok.pricing().orElseThrow();
        assertEquals(java.util.Optional.of("MIN200"), cart.promoCode());
        assertEquals(java.util.Optional.of("MIN200"), pricing.cart().promoCode());
        assertEquals(Money.parse("541.00"), pricing.cart().subtotal());
        assertEquals(Money.parse("241.00"), pricing.cart().eligibleSubtotal());
        assertEquals(Money.parse("24.10"), pricing.discount());
        assertEquals(Money.parse("516.90"), pricing.total());

        verifyConcurrentApplyAtomicity(min200, now);
    }

    private static void verifyConcurrentApplyAtomicity(PromoCode promo, java.time.Instant now) throws Exception {
        Cart raceCart = new Cart("race");
        raceCart.add(TEA, 2);
        raceCart.restorePromoCode("KEEP10");
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<?> mutator = pool.submit(() -> {
                await(start);
                for (int i = 0; i < 100; i++) {
                    raceCart.add(TEA, i % 2 == 0 ? -1 : 1);
                }
            });
            java.util.concurrent.Future<?> applier = pool.submit(() -> {
                await(start);
                for (int i = 0; i < 100; i++) {
                    PromoApplicationResult res = raceCart.applyPromoIfApplicable("MIN200", java.util.Optional.of(promo), now);
                    if (res.pricing().isPresent()) {
                        CartPricing p = res.pricing().get();
                        assertTrue(p.promo().orElseThrow().reason().isEmpty());
                        assertEquals(java.util.Optional.of("MIN200"), p.cart().promoCode());
                        assertTrue(p.cart().eligibleSubtotal().compareTo(Money.parse("200.00")) >= 0);
                        assertEquals(p.cart().subtotal().minus(p.discount()), p.total());
                    }
                }
            });
            start.countDown();
            mutator.get();
            applier.get();
        } finally {
            pool.shutdownNow();
        }
    }

    private static void await(java.util.concurrent.CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
