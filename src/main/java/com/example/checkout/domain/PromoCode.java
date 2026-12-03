package com.example.checkout.domain;

import java.time.LocalDate;

/**
 * Промокод из справочника: нормализованный код, величина скидки, период действия по Москве, лимиты и флаг активности.
 */
public record PromoCode(
        String code,
        PromoValue value,
        LocalDate validFrom,
        LocalDate validTo,
        int usageLimit,
        int usedCount,
        Money minOrderAmount,
        boolean active) {
}
