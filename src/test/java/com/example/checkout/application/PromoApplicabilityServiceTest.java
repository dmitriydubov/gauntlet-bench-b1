package com.example.checkout.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.domain.Cart;
import com.example.checkout.domain.PromoCheckResult;
import com.example.checkout.domain.PromoInapplicabilityReason;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PromoApplicabilityServiceTest {

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final InMemoryPromoCodeRepository promoCodes = new InMemoryPromoCodeRepository();
    private final AtomicInteger counter = new AtomicInteger();
    private final CartService cartService = new CartService(carts, products, () -> "cart-" + counter.incrementAndGet());
    private final PromoCodeService promoCodeService = new PromoCodeService(promoCodes);
    private final Clock clock = Clock.fixed(Instant.parse("2027-05-31T21:00:00Z"), ZoneOffset.UTC);
    private final PromoApplicabilityService service = new PromoApplicabilityService(carts, promoCodes, clock);

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\u2000"})
    void rejectsMissingOrBlankCodeBeforeCartLookup(String code) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.check("missing-cart", code));
        assertEquals(CheckoutException.Kind.INVALID, e.kind());
        assertEquals("VALIDATION", e.code());
        assertEquals("code", e.detail());
    }

    @Test
    void rejectsUnknownCartWhenCodeIsPresent() {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.check("missing-cart", "SUMMER10"));
        assertEquals(CheckoutException.Kind.NOT_FOUND, e.kind());
        assertEquals("NOT_FOUND", e.code());
        assertEquals("cart missing-cart", e.detail());
    }

    @Test
    void normalizesCodeAndEvaluatesUsingServiceClock() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        promoCodeService.create(new CreatePromoCodeCommand(
                "SUMMER10", "PERCENT", "10", "2027-06-01", "2027-08-31", 10, "500.00", true));

        PromoCheckResult applicable = service.check(cart.id(), "  summer10  ");
        assertEquals(new PromoCheckResult("SUMMER10", Optional.empty()), applicable);

        PromoCheckResult unknown = service.check(cart.id(), " ab-1 ");
        assertEquals(new PromoCheckResult("AB-1", Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE)), unknown);

        promoCodeService.create(new CreatePromoCodeCommand(
                "SS12", "PERCENT", "10", "2027-06-01", "2027-08-31", 10, "0.00", true));
        assertEquals(new PromoCheckResult("ß12", Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE)),
                service.check(cart.id(), "ß12"));
        assertEquals(new PromoCheckResult("\u0007", Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE)),
                service.check(cart.id(), "\u0007"));
        assertEquals(new PromoCheckResult("\u0000", Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE)),
                service.check(cart.id(), "\u0000"));
    }
}
