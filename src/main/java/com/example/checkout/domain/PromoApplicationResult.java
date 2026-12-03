package com.example.checkout.domain;

import java.util.Optional;

/**
 * Результат атомарной попытки закрепить промокод в корзине: итог проверки и расчёт корзины при успехе.
 */
public record PromoApplicationResult(PromoCheckResult check, Optional<CartPricing> pricing) {
}
