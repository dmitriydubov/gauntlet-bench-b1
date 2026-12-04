package com.example.checkout.application;

import com.example.checkout.domain.Order;
import java.util.function.Supplier;

/**
 * Хранилище идемпотентности оформления заказов по ключу {@code idempotencyKey}.
 */
public interface OrderIdempotencyStore {

    /**
     * Выполняет создание заказа не более одного раза для успешного {@code idempotencyKey}.
     */
    OrderPlacementResult execute(String idempotencyKey, String cartId, Supplier<Order> creator);
}
