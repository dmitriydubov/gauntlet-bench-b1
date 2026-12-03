package com.example.checkout.domain;

/**
 * Причины неприменимости промокода в порядке приоритета проверки.
 */
public enum PromoInapplicabilityReason {
    UNKNOWN_CODE,
    INACTIVE,
    NOT_STARTED,
    EXPIRED,
    USAGE_LIMIT_REACHED,
    NO_ELIGIBLE_ITEMS,
    MIN_ORDER_NOT_MET
}
