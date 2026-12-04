package com.example.checkout.application;

import com.example.checkout.domain.Money;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoUsageReservation;
import java.time.Instant;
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

    /**
     * Атомарно проверяет применимость промокода и при успехе увеличивает {@code usedCount} на единицу.
     */
    PromoUsageReservation reserveUsage(String code, Money eligibleSubtotal, Instant now);
}
