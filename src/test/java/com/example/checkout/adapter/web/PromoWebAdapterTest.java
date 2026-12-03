package com.example.checkout.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.adapter.web.ApiViews.AddItemRequest;
import com.example.checkout.adapter.web.ApiViews.ApplyPromoCodeRequest;
import com.example.checkout.adapter.web.ApiViews.CartView;
import com.example.checkout.adapter.web.PromoViews.CreatePromoCodeRequest;
import com.example.checkout.adapter.web.PromoViews.PromoCheckView;
import com.example.checkout.adapter.web.PromoViews.PromoCodeView;
import com.example.checkout.application.CartPromoService;
import com.example.checkout.application.CartService;
import com.example.checkout.application.CatalogService;
import com.example.checkout.application.CheckoutException;
import com.example.checkout.application.PromoApplicabilityService;
import com.example.checkout.application.PromoCodeService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PromoWebAdapterTest {

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final InMemoryPromoCodeRepository promoCodes = new InMemoryPromoCodeRepository();
    private final AtomicInteger counter = new AtomicInteger();
    private final CartService cartService = new CartService(carts, products, () -> "cart-" + counter.incrementAndGet());
    private final PromoCodeService promoCodeService = new PromoCodeService(promoCodes);
    private final Clock clock = Clock.fixed(Instant.parse("2027-07-01T12:00:00Z"), ZoneOffset.UTC);
    private final PromoApplicabilityService applicabilityService = new PromoApplicabilityService(
            carts, promoCodes, clock);
    private final CartPromoService cartPromoService = new CartPromoService(carts, promoCodes, clock);
    private final PromoCodeController promoController = new PromoCodeController(promoCodeService);
    private final CartController cartController = new CartController(
            cartService, applicabilityService, cartPromoService);

    @Test
    void promoControllerCreatesAndReadsPromoCodeViews() {
        PromoCodeView created = promoController.create(new CreatePromoCodeRequest(
                " summer10 ", "PERCENT", "10", "2027-06-01", "2027-08-31", 100, "1000", true));
        assertEquals(new PromoCodeView(
                "SUMMER10", "PERCENT", "10", "2027-06-01", "2027-08-31", 100, 0, "1000.00", true), created);
        assertEquals(created, promoController.get("summer10"));

        PromoCodeView fixed = promoController.create(new CreatePromoCodeRequest(
                "fixed50", "FIXED", "50", "2027-06-01", "2027-06-01", 1, null, false));
        assertEquals("FIXED", fixed.type());
        assertEquals("50.00", fixed.value());
        assertEquals("0.00", fixed.minOrderAmount());
        assertFalse(fixed.active());
    }

    @Test
    void cartControllerCreatesAddsGetsAndChecksPromo() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoController.create(new CreatePromoCodeRequest(
                "SUMMER10", "PERCENT", "10", "2027-06-01", "2027-08-31", 10, "500", true));

        CartView created = cartController.create();
        assertEquals("cart-1", created.id());
        assertThrows(CheckoutException.class, () -> cartController.addItem(created.id(), new AddItemRequest("TEA-1", null)));

        CartView updated = cartController.addItem(created.id(), new AddItemRequest("TEA-1", 1));
        assertEquals("1000.00", updated.subtotal());
        assertEquals("1000.00", updated.eligibleSubtotal());
        assertNull(updated.promo());
        assertEquals("0.00", updated.discount());
        assertEquals("1000.00", updated.total());
        assertEquals(updated, cartController.get(created.id()));

        CartView applied = cartController.applyPromo(created.id(), new ApplyPromoCodeRequest(" summer10 "));
        assertEquals(new PromoCheckView("SUMMER10", true, null), applied.promo());
        assertEquals("100.00", applied.discount());
        assertEquals("900.00", applied.total());
        assertEquals(applied, cartController.get(created.id()));

        CartView removed = cartController.removePromo(created.id());
        assertNull(removed.promo());
        assertEquals("0.00", removed.discount());
        assertEquals("1000.00", removed.total());

        PromoCheckView ok = cartController.checkPromo(created.id(), " summer10 ");
        assertEquals("SUMMER10", ok.code());
        assertTrue(ok.applicable());
        assertNull(ok.reason());

        PromoCheckView unknown = cartController.checkPromo(created.id(), "miss");
        assertEquals(new PromoCheckView("MISS", false, "UNKNOWN_CODE"), unknown);
    }

    @Test
    void cartViewMapsMixedCartEligibleSubtotalAndExpiredPromo() {
        CatalogService catalog = new CatalogService(products);
        catalog.create("TEA-1", "Tea", "500.00", false);
        catalog.create("CUP-1", "Cup", "500.00", true);
        promoController.create(new CreatePromoCodeRequest(
                "FIX500", "FIXED", "500.00", "2027-06-01", "2027-08-31", 10, "0.00", true));

        String cartId = cartController.create().id();
        cartController.addItem(cartId, new AddItemRequest("TEA-1", 2));
        CartView mixed = cartController.addItem(cartId, new AddItemRequest("CUP-1", 1));
        assertEquals("1500.00", mixed.subtotal());
        assertEquals("1000.00", mixed.eligibleSubtotal());
        assertNull(mixed.promo());
        assertEquals("0.00", mixed.discount());
        assertEquals("1500.00", mixed.total());

        CartView applied = cartController.applyPromo(cartId, new ApplyPromoCodeRequest("fix500"));
        assertEquals("1500.00", applied.subtotal());
        assertEquals("1000.00", applied.eligibleSubtotal());
        assertEquals(new PromoCheckView("FIX500", true, null), applied.promo());
        assertEquals("450.00", applied.discount());
        assertEquals("1050.00", applied.total());

        Clock expiredClock = Clock.fixed(Instant.parse("2027-08-31T21:00:00Z"), ZoneOffset.UTC);
        CartController afterExpiry = new CartController(cartService,
                new PromoApplicabilityService(carts, promoCodes, expiredClock),
                new CartPromoService(carts, promoCodes, expiredClock));
        CartView expired = afterExpiry.get(cartId);
        assertEquals("1500.00", expired.subtotal());
        assertEquals("1000.00", expired.eligibleSubtotal());
        assertEquals(new PromoCheckView("FIX500", false, "EXPIRED"), expired.promo());
        assertEquals("0.00", expired.discount());
        assertEquals("1500.00", expired.total());
    }
}
