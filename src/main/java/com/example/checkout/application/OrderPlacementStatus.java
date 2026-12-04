package com.example.checkout.application;

/**
 * Исход оформления заказа для выбора HTTP-статуса: создание нового или идемпотентный повтор.
 */
public enum OrderPlacementStatus {
    CREATED,
    REPLAYED
}
