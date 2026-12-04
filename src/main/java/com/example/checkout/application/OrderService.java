package com.example.checkout.application;

import com.example.checkout.domain.Order;
import java.util.Optional;

/**
 * Заказы: оформление из корзины с поддержкой промокодов и идемпотентности и чтение заказа.
 * Корзина и закреплённый в ней промокод после оформления заказа не меняются.
 */
public final class OrderService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;

    private final OrderRepository orders;
    private final OrderIdempotencyStore idempotencyStore;
    private final OrderAssembler assembler;

    public OrderService(
            OrderRepository orders, OrderIdempotencyStore idempotencyStore, OrderAssembler assembler) {
        this.orders = orders;
        this.idempotencyStore = idempotencyStore;
        this.assembler = assembler;
    }

    public OrderPlacementResult place(String cartId, Optional<String> idempotencyKey) {
        requireCartId(cartId);
        if (idempotencyKey.isEmpty()) {
            return new OrderPlacementResult(createAndSave(cartId), OrderPlacementStatus.CREATED);
        }
        String key = idempotencyKey.get();
        requireIdempotencyKey(key);
        return resolveIdempotent(cartId, key);
    }

    public Order get(String orderId) {
        return orders.find(orderId).orElseThrow(() -> CheckoutException.notFound("order", orderId));
    }

    private OrderPlacementResult resolveIdempotent(String cartId, String key) {
        OrderPlacementResult result = idempotencyStore.execute(key, () -> createAndSave(cartId));
        if (!result.order().cartId().equals(cartId)) {
            throw CheckoutException.conflict("IDEMPOTENCY_CONFLICT", key);
        }
        return result;
    }

    private Order createAndSave(String cartId) {
        Order order = assembler.assemble(cartId);
        orders.save(order);
        return order;
    }

    private static void requireCartId(String cartId) {
        if (cartId == null || cartId.isBlank()) {
            throw CheckoutException.invalid("cartId");
        }
    }

    private static void requireIdempotencyKey(String key) {
        if (key.isBlank() || key.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw CheckoutException.invalid("idempotencyKey");
        }
    }
}
