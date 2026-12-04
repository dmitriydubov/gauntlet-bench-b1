package com.example.checkout.application;

import com.example.checkout.domain.CartSnapshot;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.Order;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoDiscountPolicy;
import com.example.checkout.domain.PromoUsageReservation;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Сборка заказа по снимку корзины: проверка непустоты, списание использования промокода и фиксация скидки.
 */
public final class OrderAssembler {

    private final CartRepository carts;
    private final PromoCodeRepository promoCodes;
    private final IdGenerator ids;
    private final Clock clock;

    public OrderAssembler(CartRepository carts, PromoCodeRepository promoCodes, IdGenerator ids, Clock clock) {
        this.carts = carts;
        this.promoCodes = promoCodes;
        this.ids = ids;
        this.clock = clock;
    }

    public Order assemble(String cartId) {
        CartSnapshot snapshot = carts.find(cartId)
                .orElseThrow(() -> CheckoutException.notFound("cart", cartId))
                .snapshot();
        if (snapshot.lines().isEmpty()) {
            throw CheckoutException.unprocessable("EMPTY_CART", cartId);
        }
        Instant now = clock.instant();
        if (snapshot.promoCode().isEmpty()) {
            return new Order(ids.next(), snapshot.id(), snapshot.lines(), snapshot.subtotal(),
                    Optional.empty(), Money.ZERO, snapshot.subtotal(), now);
        }
        return assembleWithPromo(snapshot, snapshot.promoCode().get(), now);
    }

    private Order assembleWithPromo(CartSnapshot snapshot, String promoCode, Instant now) {
        PromoUsageReservation reservation = promoCodes.reserveUsage(promoCode, snapshot.eligibleSubtotal(), now);
        if (reservation.refusal().isPresent()) {
            throw CheckoutException.unprocessable("PROMO_NOT_APPLICABLE", reservation.refusal().get().name());
        }
        PromoCode reserved = reservation.reserved().orElseThrow();
        Money discount = PromoDiscountPolicy.calculate(reserved, snapshot.subtotal(), snapshot.eligibleSubtotal());
        return new Order(ids.next(), snapshot.id(), snapshot.lines(), snapshot.subtotal(),
                Optional.of(reserved.code()), discount, snapshot.subtotal().minus(discount), now);
    }
}
