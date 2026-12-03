package com.example.checkout.domain;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Корзина покупателя: строки товаров в порядке первого добавления и закреплённый промокод с потокобезопасным доступом.
 */
public final class Cart {

    private final Object lock = new Object();
    private final String id;
    private final Map<String, CartLine> lines = new LinkedHashMap<>();
    private Optional<String> promoCode = Optional.empty();

    public Cart(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    public String id() {
        return id;
    }

    /**
     * Добавляет товар в корзину. Повторное добавление того же SKU увеличивает количество в существующей строке.
     */
    public void add(Product product, int quantity) {
        synchronized (lock) {
            lines.merge(product.sku(), new CartLine(product, quantity),
                    (line, added) -> new CartLine(line.product(), line.quantity() + added.quantity()));
        }
    }

    public List<CartLine> lines() {
        synchronized (lock) {
            return List.copyOf(lines.values());
        }
    }

    public boolean isEmpty() {
        synchronized (lock) {
            return lines.isEmpty();
        }
    }

    public Money subtotal() {
        synchronized (lock) {
            return lines.values().stream().map(CartLine::total).reduce(Money.ZERO, Money::plus);
        }
    }

    /**
     * Сумма строк корзины без акционных товаров ({@code promotional == false}).
     */
    public Money eligibleSubtotal() {
        synchronized (lock) {
            return lines.values().stream()
                    .filter(line -> !line.product().promotional())
                    .map(CartLine::total)
                    .reduce(Money.ZERO, Money::plus);
        }
    }

    public Optional<String> promoCode() {
        synchronized (lock) {
            return promoCode;
        }
    }

    /**
     * Закрепляет нормализованный код промокода вместо прежнего и возвращает атомарный снимок корзины.
     */
    public CartSnapshot applyPromoCode(String normalizedCode) {
        String code = Objects.requireNonNull(normalizedCode, "promoCode");
        if (code.isBlank()) {
            throw new IllegalArgumentException("promoCode must not be blank");
        }
        synchronized (lock) {
            this.promoCode = Optional.of(code);
            return snapshot();
        }
    }

    /**
     * Атомарно проверяет применимость промокода по текущей корзине, при успехе закрепляет его и рассчитывает скидку.
     */
    public PromoApplicationResult applyPromoIfApplicable(
            String normalizedCode, Optional<PromoCode> promo, Instant now) {
        String code = Objects.requireNonNull(normalizedCode, "promoCode");
        if (code.isBlank()) {
            throw new IllegalArgumentException("promoCode must not be blank");
        }
        synchronized (lock) {
            PromoCheckResult check = PromoApplicabilityPolicy.evaluate(code, promo, eligibleSubtotal(), now);
            if (check.reason().isPresent()) {
                return new PromoApplicationResult(check, Optional.empty());
            }
            this.promoCode = Optional.of(code);
            CartSnapshot updated = snapshot();
            CartPricing pricing = PromoDiscountPolicy.priceApplicable(updated, promo.orElseThrow(), check);
            return new PromoApplicationResult(check, Optional.of(pricing));
        }
    }

    /**
     * Снимает закреплённый промокод и возвращает атомарный снимок корзины.
     */
    public CartSnapshot removePromoCode() {
        synchronized (lock) {
            this.promoCode = Optional.empty();
            return snapshot();
        }
    }

    /**
     * Возвращает согласованный снимок строк, сумм и промокода корзины под одной блокировкой.
     */
    public CartSnapshot snapshot() {
        synchronized (lock) {
            return new CartSnapshot(id, List.copyOf(lines.values()), subtotal(), eligibleSubtotal(), promoCode);
        }
    }
}
