package com.example.checkout.application;

/**
 * Входные данные команды создания промокода до валидации и нормализации.
 */
public record CreatePromoCodeCommand(
        String code,
        String type,
        String value,
        String validFrom,
        String validTo,
        Integer usageLimit,
        String minOrderAmount,
        Boolean active) {
}
