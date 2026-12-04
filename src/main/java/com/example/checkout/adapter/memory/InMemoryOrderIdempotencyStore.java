package com.example.checkout.adapter.memory;

import com.example.checkout.application.CheckoutException;
import com.example.checkout.application.OrderIdempotencyStore;
import com.example.checkout.application.OrderPlacementResult;
import com.example.checkout.application.OrderPlacementStatus;
import com.example.checkout.domain.Order;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Потокобезопасное хранилище идемпотентности в памяти с сериализацией одновременных запросов по одному ключу.
 */
public final class InMemoryOrderIdempotencyStore implements OrderIdempotencyStore {

    private final Map<String, Order> completed = new ConcurrentHashMap<>();
    private final Map<String, KeySlot> slots = new ConcurrentHashMap<>();

    @Override
    public OrderPlacementResult execute(String idempotencyKey, String cartId, Supplier<Order> creator) {
        KeySlot slot = acquireSlot(idempotencyKey);
        try {
            synchronized (slot) {
                return resolveInSlot(idempotencyKey, cartId, creator);
            }
        } finally {
            releaseSlot(idempotencyKey);
        }
    }

    int activeSlotCount() {
        return slots.size();
    }

    private KeySlot acquireSlot(String idempotencyKey) {
        return slots.compute(idempotencyKey, (ignoredKey, current) -> {
            KeySlot slot = current == null ? new KeySlot() : current;
            slot.waiters++;
            return slot;
        });
    }

    private void releaseSlot(String idempotencyKey) {
        slots.computeIfPresent(idempotencyKey, (ignoredKey, current) -> {
            current.waiters--;
            return current.waiters == 0 ? null : current;
        });
    }

    private OrderPlacementResult resolveInSlot(String idempotencyKey, String cartId, Supplier<Order> creator) {
        Order existing = completed.get(idempotencyKey);
        if (existing != null) {
            return replayOrConflict(idempotencyKey, cartId, existing);
        }
        return createAndStore(idempotencyKey, creator);
    }

    private OrderPlacementResult createAndStore(String idempotencyKey, Supplier<Order> creator) {
        Order created = creator.get();
        completed.put(idempotencyKey, created);
        return new OrderPlacementResult(created, OrderPlacementStatus.CREATED);
    }

    private static OrderPlacementResult replayOrConflict(String idempotencyKey, String cartId, Order existing) {
        if (!existing.cartId().equals(cartId)) {
            throw CheckoutException.conflict("IDEMPOTENCY_CONFLICT", idempotencyKey);
        }
        return new OrderPlacementResult(existing, OrderPlacementStatus.REPLAYED);
    }

    private static final class KeySlot {
        private int waiters;
    }
}
