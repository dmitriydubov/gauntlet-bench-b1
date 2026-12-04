package com.example.checkout.application;

import com.example.checkout.domain.Order;

/**
 * Результат оформления заказа: сам заказ и признак создания либо идемпотентного повтора.
 */
public record OrderPlacementResult(Order order, OrderPlacementStatus status) {
}
