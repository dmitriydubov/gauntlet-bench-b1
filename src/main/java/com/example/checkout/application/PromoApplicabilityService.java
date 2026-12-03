package com.example.checkout.application;

import com.example.checkout.domain.Cart;
import com.example.checkout.domain.PromoApplicabilityPolicy;
import com.example.checkout.domain.PromoCheckResult;
import com.example.checkout.domain.PromoCodeRules;
import java.time.Clock;

/**
 * Проверка применимости промокода к корзине с учётом часов сервиса.
 */
public final class PromoApplicabilityService {

    private final CartRepository carts;
    private final PromoCodeRepository promoCodes;
    private final Clock clock;

    public PromoApplicabilityService(CartRepository carts, PromoCodeRepository promoCodes, Clock clock) {
        this.carts = carts;
        this.promoCodes = promoCodes;
        this.clock = clock;
    }

    public PromoCheckResult check(String cartId, String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            throw CheckoutException.invalid("code");
        }
        Cart cart = carts.find(cartId).orElseThrow(() -> CheckoutException.notFound("cart", cartId));
        String normalized = PromoCodeRules.normalize(rawCode);
        return PromoApplicabilityPolicy.evaluate(normalized, promoCodes.find(normalized), cart, clock.instant());
    }
}
