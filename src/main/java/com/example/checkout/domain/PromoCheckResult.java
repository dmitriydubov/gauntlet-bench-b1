package com.example.checkout.domain;

import java.util.Optional;

/**
 * Результат проверки применимости промокода к корзине. Пустая {@code reason} означает, что промокод применим.
 */
public record PromoCheckResult(String code, Optional<PromoInapplicabilityReason> reason) {
}
