package com.example.checkout.domain;

import java.util.List;
import java.util.Optional;

/**
 * Неизменяемый атомарный снимок состояния корзины: строки, итоговые суммы и закреплённый промокод.
 */
public record CartSnapshot(
        String id,
        List<CartLine> lines,
        Money subtotal,
        Money eligibleSubtotal,
        Optional<String> promoCode) {

    public CartSnapshot {
        lines = List.copyOf(lines);
    }
}
