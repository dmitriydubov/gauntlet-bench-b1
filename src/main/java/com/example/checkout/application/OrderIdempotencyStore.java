package com.example.checkout.application;

import com.example.checkout.domain.Order;
import java.util.function.Supplier;

/**
 * Хранилище идемпотентности оформления заказов по ключу {@code idempotencyKey}.
 */
public interface OrderIdempotencyStore {

    /**
     * Выполняет {@code creator} не более одного раза для успешного {@code idempotencyKey}, сериализуя
     * одновременные вызовы с тем же ключом. При наличии сохранённого заказа возвращает его со статусом
     * {@code REPLAYED} без вызова {@code creator}; при исключении ключ остаётся свободным.
     */
    OrderPlacementResult execute(String idempotencyKey, Supplier<Order> creator);
}
