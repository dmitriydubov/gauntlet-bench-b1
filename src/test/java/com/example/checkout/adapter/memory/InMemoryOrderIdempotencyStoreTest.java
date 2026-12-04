package com.example.checkout.adapter.memory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.application.CheckoutException;
import com.example.checkout.application.OrderPlacementResult;
import com.example.checkout.application.OrderPlacementStatus;
import com.example.checkout.domain.CartLine;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.Order;
import com.example.checkout.domain.Product;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class InMemoryOrderIdempotencyStoreTest {

    private static final Instant NOW = Instant.parse("2027-07-01T12:00:00Z");
    private static final Product TEA = new Product("TEA-1", "Tea", Money.parse("100.00"), false);

    @Test
    void createsReplaysConflictsAndCleansUpSlotAfterSuccessAndFailure() {
        InMemoryOrderIdempotencyStore store = new InMemoryOrderIdempotencyStore();
        AtomicInteger calls = new AtomicInteger();

        OrderPlacementResult created = store.execute("k1", "cart-1", () -> {
            assertEquals(1, store.activeSlotCount());
            return order("ord-" + calls.incrementAndGet(), "cart-1");
        });
        assertEquals(OrderPlacementStatus.CREATED, created.status());
        assertEquals("ord-1", created.order().id());
        assertEquals(0, store.activeSlotCount());

        OrderPlacementResult replayed = store.execute("k1", "cart-1", () -> {
            calls.incrementAndGet();
            return order("ord-2", "cart-1");
        });
        assertEquals(OrderPlacementStatus.REPLAYED, replayed.status());
        assertEquals(created.order(), replayed.order());
        assertEquals(1, calls.get());
        assertEquals(0, store.activeSlotCount());

        CheckoutException conflict = assertThrows(CheckoutException.class,
                () -> store.execute("k1", "cart-2", () -> order("ord-3", "cart-2")));
        assertEquals(CheckoutException.Kind.CONFLICT, conflict.kind());
        assertEquals("IDEMPOTENCY_CONFLICT", conflict.code());
        assertEquals("k1", conflict.detail());
        assertEquals(0, store.activeSlotCount());
    }

    @Test
    void releasesKeyOnFailureAndKeepsSlotAliveForWaitingThread() throws Exception {
        InMemoryOrderIdempotencyStore store = new InMemoryOrderIdempotencyStore();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Thread> secondThread = new java.util.concurrent.atomic.AtomicReference<>();
        CountDownLatch secondStarted = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> assertThrows(CheckoutException.class, () ->
                    store.execute("k-fail", "cart-1", () -> {
                        firstEntered.countDown();
                        await(releaseFirst);
                        throw CheckoutException.unprocessable("EMPTY_CART", "cart-1");
                    })));
            assertTrue(firstEntered.await(5, TimeUnit.SECONDS));

            Future<OrderPlacementResult> second = pool.submit(() -> {
                secondThread.set(Thread.currentThread());
                secondStarted.countDown();
                return store.execute("k-fail", "cart-1", () -> {
                    assertEquals(1, store.activeSlotCount());
                    return order("ord-after-fail", "cart-1");
                });
            });
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            waitUntilBlocked(secondThread.get());
            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            OrderPlacementResult created = second.get(5, TimeUnit.SECONDS);
            assertEquals(OrderPlacementStatus.CREATED, created.status());
            assertEquals("ord-after-fail", created.order().id());
            assertEquals(0, store.activeSlotCount());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void waitUntilBlocked(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (thread.getState() != Thread.State.BLOCKED && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertEquals(Thread.State.BLOCKED, thread.getState());
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(5, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static Order order(String id, String cartId) {
        return new Order(id, cartId, List.of(new CartLine(TEA, 1)), Money.parse("100.00"),
                Optional.empty(), Money.ZERO, Money.parse("100.00"), NOW);
    }
}
