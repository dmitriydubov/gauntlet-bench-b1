package com.example.checkout.domain;

import java.util.Optional;

/**
 * Рассчитанное состояние корзины: снимок, статус закреплённого промокода, скидка и итог к оплате.
 */
public record CartPricing(
        CartSnapshot cart,
        Optional<PromoCheckResult> promo,
        Money discount,
        Money total) {
}
