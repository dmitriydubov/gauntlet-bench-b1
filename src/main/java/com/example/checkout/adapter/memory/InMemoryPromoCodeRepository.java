package com.example.checkout.adapter.memory;

import com.example.checkout.application.PromoCodeRepository;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoUsagePolicy;
import com.example.checkout.domain.PromoUsageReservation;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Хранилище промокодов в памяти процесса.
 */
public final class InMemoryPromoCodeRepository extends UniqueInMemoryStore<PromoCode> implements PromoCodeRepository {

    @Override
    protected String keyOf(PromoCode promoCode) {
        return promoCode.code();
    }

    @Override
    public PromoUsageReservation reserveUsage(String code, Money eligibleSubtotal, Instant now) {
        AtomicReference<PromoUsageReservation> outcome = new AtomicReference<>();
        update(code, current -> {
            PromoUsageReservation reservation = PromoUsagePolicy.reserve(
                    code, Optional.ofNullable(current), eligibleSubtotal, now);
            outcome.set(reservation);
            return reservation.reserved().orElse(current);
        });
        return outcome.get();
    }
}
