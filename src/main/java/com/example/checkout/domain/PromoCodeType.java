package com.example.checkout.domain;

import java.util.Optional;

/**
 * Тип скидки промокода.
 */
public enum PromoCodeType {
    PERCENT,
    FIXED;

    public static Optional<PromoCodeType> parse(String raw) {
        if ("PERCENT".equals(raw)) {
            return Optional.of(PERCENT);
        }
        if ("FIXED".equals(raw)) {
            return Optional.of(FIXED);
        }
        return Optional.empty();
    }
}
