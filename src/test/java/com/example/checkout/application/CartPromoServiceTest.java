package com.example.checkout.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.domain.Cart;
import com.example.checkout.domain.CartLine;
import com.example.checkout.domain.CartPricing;
import com.example.checkout.domain.CartSnapshot;
import com.example.checkout.domain.FixedValue;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.PercentValue;
import com.example.checkout.domain.PromoCheckResult;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoInapplicabilityReason;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CartPromoServiceTest {

    private static final Instant IN_RANGE = Instant.parse("2027-07-01T12:00:00Z");
    private static final LocalDate FROM = LocalDate.of(2027, 6, 1);
    private static final LocalDate TO = LocalDate.of(2027, 8, 31);

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final InMemoryPromoCodeRepository promoCodes = new InMemoryPromoCodeRepository();
    private final CartService cartService = new CartService(carts, products, () -> "cart-1");
    private final CartPromoService service = new CartPromoService(
            carts, promoCodes, Clock.fixed(IN_RANGE, ZoneOffset.UTC));

    @Test
    void appliesReplacesAndRemovesPromoCodeWithNormalizedCode() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodes.add(percentPromo("SUMMER10", 10, 10, 0, true));
        promoCodes.add(fixedPromo("FIX200", "200.00"));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);

        CartPricing applied = service.apply(cart.id(), "  summer10  ");
        assertEquals(Optional.of(new PromoCheckResult("SUMMER10", Optional.empty())), applied.promo());
        assertEquals(Money.parse("100.00"), applied.discount());
        assertEquals(Money.parse("900.00"), applied.total());

        CartPricing replaced = service.apply(cart.id(), "fix200");
        assertEquals("FIX200", replaced.promo().orElseThrow().code());
        assertEquals(Money.parse("200.00"), replaced.discount());

        CartPricing removed = service.remove(cart.id());
        assertEquals(Optional.empty(), removed.promo());
        assertEquals(Money.ZERO, removed.discount());
        assertEquals(Money.parse("1000.00"), removed.total());
        assertEquals(Optional.empty(), service.remove(cart.id()).promo());
    }

    @Test
    void validatesCodeBeforeCartLookupAndRefusesMissingCart() {
        CheckoutException nullCode = assertThrows(CheckoutException.class, () -> service.apply("none", null));
        assertEquals(CheckoutException.Kind.INVALID, nullCode.kind());
        assertEquals("code", nullCode.detail());
        CheckoutException blankCode = assertThrows(CheckoutException.class, () -> service.apply("none", "   "));
        assertEquals(CheckoutException.Kind.INVALID, blankCode.kind());
        assertEquals("code", blankCode.detail());

        CheckoutException applyMissing = assertThrows(CheckoutException.class, () -> service.apply("none", "SUMMER10"));
        assertEquals(CheckoutException.Kind.NOT_FOUND, applyMissing.kind());
        assertEquals("cart none", applyMissing.detail());

        CheckoutException removeMissing = assertThrows(CheckoutException.class, () -> service.remove("none"));
        assertEquals(CheckoutException.Kind.NOT_FOUND, removeMissing.kind());
        assertEquals("cart none", removeMissing.detail());
    }

    @Test
    void refusesInapplicablePromoWithoutChangingPreviousPromo() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodes.add(percentPromo("SUMMER10", 10, 10, 0, true));
        promoCodes.add(percentPromo("LIMIT1", 10, 1, 1, true));
        promoCodes.add(percentPromo("OFF10", 10, 10, 0, false));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        service.apply(cart.id(), "SUMMER10");

        CheckoutException exhausted = assertThrows(CheckoutException.class, () -> service.apply(cart.id(), "LIMIT1"));
        assertEquals(CheckoutException.Kind.UNPROCESSABLE, exhausted.kind());
        assertEquals("PROMO_NOT_APPLICABLE", exhausted.code());
        assertEquals("USAGE_LIMIT_REACHED", exhausted.detail());

        CheckoutException inactive = assertThrows(CheckoutException.class, () -> service.apply(cart.id(), "OFF10"));
        assertEquals("INACTIVE", inactive.detail());

        CartPricing after = service.price(cartService.get(cart.id()));
        assertEquals(Optional.of(new PromoCheckResult("SUMMER10", Optional.empty())), after.promo());
        assertEquals(Money.parse("100.00"), after.discount());
    }

    @Test
    void applyCallsClockOnceAndPriceRecalculatesOnExpiry() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodes.add(percentPromo("SUMMER10", 10, 10, 0, true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);

        AtomicInteger calls = new AtomicInteger();
        Clock ticking = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return calls.incrementAndGet() == 1
                        ? Instant.parse("2027-08-31T20:59:59Z")
                        : Instant.parse("2027-08-31T21:00:00Z");
            }
        };
        CartPromoService timed = new CartPromoService(carts, promoCodes, ticking);
        CartPricing applied = timed.apply(cart.id(), "SUMMER10");
        assertEquals(1, calls.get());
        assertTrue(applied.promo().orElseThrow().reason().isEmpty());
        assertEquals(Money.parse("100.00"), applied.discount());

        CartPricing expired = timed.price(cartService.get(cart.id()));
        assertEquals(Optional.of(PromoInapplicabilityReason.EXPIRED), expired.promo().orElseThrow().reason());
        assertEquals(Money.ZERO, expired.discount());
        assertEquals(Money.parse("1000.00"), expired.total());
    }

    @Test
    void applyAndRemovePersistPromoStateInCopyingRepository() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodes.add(percentPromo("SUMMER10", 10, 10, 0, true));
        CopyingCartRepository copying = new CopyingCartRepository();
        CartService persistentCarts = new CartService(copying, products, () -> "cart-copy");
        CartPromoService persistentPromo = new CartPromoService(
                copying, promoCodes, Clock.fixed(IN_RANGE, ZoneOffset.UTC));

        Cart cart = persistentCarts.create();
        persistentCarts.addItem(cart.id(), "TEA-1", 1);
        int savesBefore = copying.saveCount();
        assertThrows(CheckoutException.class, () -> persistentPromo.apply(cart.id(), "MISSING10"));
        assertEquals(savesBefore, copying.saveCount());

        persistentPromo.apply(cart.id(), "SUMMER10");
        assertEquals(savesBefore + 1, copying.saveCount());
        assertEquals(Optional.of("SUMMER10"), persistentCarts.get(cart.id()).promoCode());

        persistentPromo.remove(cart.id());
        assertEquals(savesBefore + 2, copying.saveCount());
        assertEquals(Optional.empty(), persistentCarts.get(cart.id()).promoCode());
    }

    @Test
    void priceWithoutPromoAndApplyOnMixedCartUseEligibleSubtotalAndSubtotalCap() {
        CatalogService catalog = new CatalogService(products);
        catalog.create("TEA-1", "Tea", "500.00", false);
        catalog.create("CUP-1", "Cup", "500.00", true);
        promoCodes.add(fixedPromo("FIX500", "500.00"));
        promoCodes.add(new PromoCode("MIN1000", new PercentValue(10), FROM, TO, 10, 0, Money.parse("1000.00"), true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "CUP-1", 1);

        CartPricing noPromo = service.price(cartService.get(cart.id()));
        assertEquals(Optional.empty(), noPromo.promo());
        assertEquals(Money.ZERO, noPromo.discount());
        assertEquals(Money.parse("500.00"), noPromo.total());
        assertEquals(Money.ZERO, noPromo.cart().eligibleSubtotal());

        CheckoutException noEligible = assertThrows(CheckoutException.class, () -> service.apply(cart.id(), "FIX500"));
        assertEquals("NO_ELIGIBLE_ITEMS", noEligible.detail());

        cartService.addItem(cart.id(), "TEA-1", 1);
        CheckoutException belowMin = assertThrows(CheckoutException.class, () -> service.apply(cart.id(), "MIN1000"));
        assertEquals("MIN_ORDER_NOT_MET", belowMin.detail());

        cartService.addItem(cart.id(), "TEA-1", 1);
        CartPricing applied = service.apply(cart.id(), "FIX500");
        assertEquals(Money.parse("450.00"), applied.discount());
        assertEquals(Money.parse("1050.00"), applied.total());

        CartPricing idempotent = service.apply(cart.id(), "  fix500  ");
        assertEquals(Optional.of(new PromoCheckResult("FIX500", Optional.empty())), idempotent.promo());
        assertEquals(Money.parse("450.00"), idempotent.discount());
        assertEquals(Money.parse("1050.00"), idempotent.total());
    }

    @Test
    void rejectsEmptyCodeUnknownFormatAndExpiredReapplyWithoutClearingAttachedPromo() {
        CheckoutException emptyCode = assertThrows(CheckoutException.class, () -> service.apply("none", ""));
        assertEquals(CheckoutException.Kind.INVALID, emptyCode.kind());
        assertEquals("code", emptyCode.detail());

        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodes.add(percentPromo("SUMMER10", 10, 10, 0, true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);

        CheckoutException badFormat = assertThrows(CheckoutException.class, () -> service.apply(cart.id(), "ab-1"));
        assertEquals(CheckoutException.Kind.UNPROCESSABLE, badFormat.kind());
        assertEquals("UNKNOWN_CODE", badFormat.detail());

        service.apply(cart.id(), "SUMMER10");
        CartPromoService afterExpiry = new CartPromoService(
                carts, promoCodes, Clock.fixed(Instant.parse("2027-08-31T21:00:00Z"), ZoneOffset.UTC));
        CheckoutException expired = assertThrows(CheckoutException.class, () -> afterExpiry.apply(cart.id(), "SUMMER10"));
        assertEquals("EXPIRED", expired.detail());

        CartPricing preserved = afterExpiry.price(cartService.get(cart.id()));
        assertEquals(Optional.of(new PromoCheckResult("SUMMER10", Optional.of(PromoInapplicabilityReason.EXPIRED))),
                preserved.promo());
        assertEquals(Money.ZERO, preserved.discount());
        assertEquals(Money.parse("1000.00"), preserved.total());
    }

    private static PromoCode percentPromo(String code, int percent, int limit, int used, boolean active) {
        return new PromoCode(code, new PercentValue(percent), FROM, TO, limit, used, Money.ZERO, active);
    }

    private static PromoCode fixedPromo(String code, String amount) {
        return new PromoCode(code, new FixedValue(Money.parse(amount)), FROM, TO, 10, 0, Money.ZERO, true);
    }

    private static final class CopyingCartRepository implements CartRepository {

        private final Map<String, CartSnapshot> stored = new HashMap<>();
        private int saves;

        int saveCount() {
            return saves;
        }

        @Override
        public void save(Cart cart) {
            saves++;
            stored.put(cart.id(), cart.snapshot());
        }

        @Override
        public Optional<Cart> find(String id) {
            CartSnapshot snapshot = stored.get(id);
            if (snapshot == null) {
                return Optional.empty();
            }
            Cart copy = new Cart(id);
            for (CartLine line : snapshot.lines()) {
                copy.add(line.product(), line.quantity());
            }
            snapshot.promoCode().ifPresent(copy::restorePromoCode);
            return Optional.of(copy);
        }
    }
}
