package com.example.checkout.adapter.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.domain.Money;
import com.example.checkout.domain.PercentValue;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoInapplicabilityReason;
import com.example.checkout.domain.PromoUsageReservation;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class InMemoryPromoCodeRepositoryTest {

    private static final Instant NOW = Instant.parse("2027-07-01T12:00:00Z");

    @Test
    void reservesUsageAtomicallyAndPreservesStoredPromoOnRefusal() {
        InMemoryPromoCodeRepository repo = new InMemoryPromoCodeRepository();
        PromoCode promo = new PromoCode(
                "LIMIT2", new PercentValue(10), LocalDate.of(2027, 6, 1), LocalDate.of(2027, 8, 31),
                2, 0, Money.parse("500.00"), true);
        assertTrue(repo.add(promo));

        PromoUsageReservation unknown = repo.reserveUsage("UNKNOWN", Money.parse("1000.00"), NOW);
        assertEquals(Optional.of(PromoInapplicabilityReason.UNKNOWN_CODE), unknown.refusal());
        assertTrue(repo.find("UNKNOWN").isEmpty());

        PromoUsageReservation belowMin = repo.reserveUsage("LIMIT2", Money.parse("499.99"), NOW);
        assertEquals(Optional.of(PromoInapplicabilityReason.MIN_ORDER_NOT_MET), belowMin.refusal());
        assertEquals(0, repo.find("LIMIT2").orElseThrow().usedCount());

        PromoUsageReservation first = repo.reserveUsage("LIMIT2", Money.parse("500.00"), NOW);
        assertEquals(1, first.reserved().orElseThrow().usedCount());
        assertEquals(1, repo.find("LIMIT2").orElseThrow().usedCount());

        PromoUsageReservation second = repo.reserveUsage("LIMIT2", Money.parse("500.00"), NOW);
        assertEquals(2, second.reserved().orElseThrow().usedCount());
        assertEquals(2, repo.find("LIMIT2").orElseThrow().usedCount());

        PromoUsageReservation third = repo.reserveUsage("LIMIT2", Money.parse("500.00"), NOW);
        assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED), third.refusal());
        assertEquals(2, repo.find("LIMIT2").orElseThrow().usedCount());
    }

    @Test
    void concurrentReservationsNeverExceedUsageLimit() throws Exception {
        InMemoryPromoCodeRepository repo = new InMemoryPromoCodeRepository();
        repo.add(new PromoCode("RACE5", new PercentValue(10), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 5, 0, Money.ZERO, true));
        int threads = 20;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<PromoUsageReservation>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return repo.reserveUsage("RACE5", Money.parse("1000.00"), NOW);
                }));
            }
            assertTrue(ready.await(5, java.util.concurrent.TimeUnit.SECONDS));
            go.countDown();
            int reserved = 0;
            int refused = 0;
            for (Future<PromoUsageReservation> f : futures) {
                PromoUsageReservation res = f.get();
                if (res.reserved().isPresent()) {
                    reserved++;
                } else {
                    assertEquals(Optional.of(PromoInapplicabilityReason.USAGE_LIMIT_REACHED), res.refusal());
                    refused++;
                }
            }
            assertEquals(5, reserved);
            assertEquals(15, refused);
            assertEquals(5, repo.find("RACE5").orElseThrow().usedCount());
        } finally {
            pool.shutdownNow();
        }
    }
}
