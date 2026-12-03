package com.example.checkout.application;

import com.example.checkout.domain.Cart;
import com.example.checkout.domain.CartPricing;
import com.example.checkout.domain.CartSnapshot;
import com.example.checkout.domain.PromoApplicabilityPolicy;
import com.example.checkout.domain.PromoCheckResult;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoCodeRules;
import com.example.checkout.domain.PromoDiscountPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Применение и снятие промокода корзины и расчёт скидки по единому атомарному снимку и часам сервиса.
 */
public final class CartPromoService {

    private static final String PROMO_NOT_APPLICABLE = "PROMO_NOT_APPLICABLE";

    private final CartRepository carts;
    private final PromoCodeRepository promoCodes;
    private final Clock clock;

    public CartPromoService(CartRepository carts, PromoCodeRepository promoCodes, Clock clock) {
        this.carts = carts;
        this.promoCodes = promoCodes;
        this.clock = clock;
    }

    public CartPricing price(Cart cart) {
        CartSnapshot snapshot = cart.snapshot();
        if (snapshot.promoCode().isEmpty()) {
            return PromoDiscountPolicy.withoutPromo(snapshot);
        }
        String code = snapshot.promoCode().get();
        return PromoDiscountPolicy.price(snapshot, promoCodes.find(code), clock.instant());
    }

    public CartPricing apply(String cartId, String rawCode) {
        String normalized = requireNormalizedCode(rawCode);
        Cart cart = findCart(cartId);
        Instant now = clock.instant();
        Optional<PromoCode> promo = promoCodes.find(normalized);
        PromoCheckResult check = PromoApplicabilityPolicy.evaluate(
                normalized, promo, cart.snapshot().eligibleSubtotal(), now);
        if (check.reason().isPresent()) {
            throw CheckoutException.unprocessable(PROMO_NOT_APPLICABLE, check.reason().get().name());
        }
        CartSnapshot updated = cart.applyPromoCode(normalized);
        carts.save(cart);
        return PromoDiscountPolicy.price(updated, promo, now);
    }

    public CartPricing remove(String cartId) {
        Cart cart = findCart(cartId);
        CartSnapshot updated = cart.removePromoCode();
        carts.save(cart);
        return PromoDiscountPolicy.withoutPromo(updated);
    }

    private Cart findCart(String cartId) {
        return carts.find(cartId).orElseThrow(() -> CheckoutException.notFound("cart", cartId));
    }

    private static String requireNormalizedCode(String rawCode) {
        if (rawCode == null) {
            throw CheckoutException.invalid("code");
        }
        String normalized = PromoCodeRules.normalize(rawCode);
        if (normalized.isEmpty()) {
            throw CheckoutException.invalid("code");
        }
        return normalized;
    }
}
