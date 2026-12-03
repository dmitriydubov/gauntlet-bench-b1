package com.example.checkout.adapter.memory;

import com.example.checkout.application.PromoCodeRepository;
import com.example.checkout.domain.PromoCode;

/**
 * Хранилище промокодов в памяти процесса.
 */
public final class InMemoryPromoCodeRepository extends UniqueInMemoryStore<PromoCode> implements PromoCodeRepository {

    @Override
    protected String keyOf(PromoCode promoCode) {
        return promoCode.code();
    }
}
