package com.example.checkout.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/**
 * Расчёт скидки и итоговой суммы корзины с ограничением по потолку 30 % от общей суммы корзины (HALF_EVEN).
 */
public final class PromoDiscountPolicy {

    private static final BigDecimal MAX_DISCOUNT_PERCENT = BigDecimal.valueOf(30);
    private static final int PERCENT_SCALE_SHIFT = 2;

    private PromoDiscountPolicy() {
    }

    /**
     * Вычисляет скидку для применимого промокода: минимум из предварительной скидки и 30 % от {@code subtotal}.
     */
    public static Money calculate(PromoCode promo, Money subtotal, Money eligibleSubtotal) {
        Money raw = promo.value().rawDiscount(eligibleSubtotal);
        Money cap = Money.of(subtotal.amount().multiply(MAX_DISCOUNT_PERCENT).movePointLeft(PERCENT_SCALE_SHIFT));
        return Money.of(raw.amount().min(cap.amount()));
    }

    /**
     * Формирует расчёт корзины без закреплённого промокода.
     */
    public static CartPricing withoutPromo(CartSnapshot snapshot) {
        return new CartPricing(snapshot, Optional.empty(), Money.ZERO, snapshot.subtotal());
    }

    /**
     * Рассчитывает скидку и итог для уже подтверждённого применимого промокода без повторной проверки.
     */
    public static CartPricing priceApplicable(CartSnapshot snapshot, PromoCode promo, PromoCheckResult check) {
        Money discount = calculate(promo, snapshot.subtotal(), snapshot.eligibleSubtotal());
        return new CartPricing(snapshot, Optional.of(check), discount, snapshot.subtotal().minus(discount));
    }

    /**
     * Рассчитывает применимость закреплённого промокода, скидку и итог по атомарному снимку корзины.
     */
    public static CartPricing price(CartSnapshot snapshot, Optional<PromoCode> promo, Instant now) {
        if (snapshot.promoCode().isEmpty()) {
            return withoutPromo(snapshot);
        }
        String code = snapshot.promoCode().get();
        PromoCheckResult check = PromoApplicabilityPolicy.evaluate(code, promo, snapshot.eligibleSubtotal(), now);
        if (check.reason().isPresent()) {
            return new CartPricing(snapshot, Optional.of(check), Money.ZERO, snapshot.subtotal());
        }
        return priceApplicable(snapshot, promo.orElseThrow(), check);
    }
}
