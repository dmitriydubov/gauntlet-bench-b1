package com.example.checkout.application;

import com.example.checkout.domain.PromoCode;
import java.util.Optional;

/**
 * Хранилище промокодов.
 */
public interface PromoCodeRepository {

    /**
     * Добавляет промокод; возвращает {@code false}, если код уже существует (хранилище не меняется).
     */
    boolean add(PromoCode promoCode);

    Optional<PromoCode> find(String code);
}
