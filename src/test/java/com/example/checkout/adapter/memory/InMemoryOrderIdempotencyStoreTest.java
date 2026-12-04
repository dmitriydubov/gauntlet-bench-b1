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
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.awaitility.Awaitility;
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
        AtomicBoolean firstInside = new AtomicBoolean();
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondEntered = new CountDownLatch(1);
        AtomicBoolean secondInside = new AtomicBoolean();
        CountDownLatch releaseSecond = new CountDownLatch(1);
        AtomicInteger thirdCreatorCalls = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            Future<?> first = pool.submit(() -> runWithSignal(firstEntered, () ->
                    assertThrows(CheckoutException.class, () -> store.execute("k-fail", "cart-1", () -> {
                        firstInside.set(true);
                        firstEntered.countDown();
                        await(releaseFirst);
                        throw CheckoutException.unprocessable("EMPTY_CART", "cart-1");
                    }))));
            assertTrue(firstEntered.await(5, TimeUnit.SECONDS));
            assertTrue(firstInside.get());

            Future<OrderPlacementResult> second = submitAndAwaitBlocked(pool, secondInside::get, () ->
                    callWithSignal(secondEntered, () -> store.execute("k-fail", "cart-1", () -> {
                        secondInside.set(true);
                        secondEntered.countDown();
                        await(releaseSecond);
                        return order("ord-after-fail", "cart-1");
                    })));

            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            assertTrue(secondEntered.await(5, TimeUnit.SECONDS));
            assertTrue(secondInside.get());
            assertEquals(1, store.activeSlotCount());

            Future<OrderPlacementResult> third = submitAndAwaitBlocked(
                    pool, () -> thirdCreatorCalls.get() > 0,
                    () -> store.execute("k-fail", "cart-1", () -> {
                        thirdCreatorCalls.incrementAndGet();
                        return order("ord-duplicate", "cart-1");
                    }));

            releaseSecond.countDown();
            OrderPlacementResult created = second.get(5, TimeUnit.SECONDS);
            OrderPlacementResult replayed = third.get(5, TimeUnit.SECONDS);
            assertEquals(OrderPlacementStatus.CREATED, created.status());
            assertEquals("ord-after-fail", created.order().id());
            assertEquals(OrderPlacementStatus.REPLAYED, replayed.status());
            assertEquals(created.order(), replayed.order());
            assertEquals(0, thirdCreatorCalls.get());
            assertEquals(0, store.activeSlotCount());
        } finally {
            releaseFirst.countDown();
            releaseSecond.countDown();
            pool.shutdownNow();
        }
    }

    private static <T> Future<T> submitAndAwaitBlocked(
            ExecutorService pool, BooleanSupplier bypassedLock, Callable<T> action) throws InterruptedException {
        AtomicReference<Thread> thread = new AtomicReference<>();
        CountDownLatch started = new CountDownLatch(1);
        Future<T> future = pool.submit(() -> {
            thread.set(Thread.currentThread());
            started.countDown();
            return action.call();
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(5))
                .pollInSameThread()
                .failFast("waiting thread bypassed or exited slot lock",
                        () -> bypassedLock.getAsBoolean() || future.isDone())
                .until(() -> thread.get().getState() == Thread.State.BLOCKED);
        return future;
    }

    private static void runWithSignal(CountDownLatch signal, Runnable action) {
        try {
            action.run();
        } finally {
            signal.countDown();
        }
    }

    private static <T> T callWithSignal(CountDownLatch signal, Supplier<T> action) {
        try {
            return action.get();
        } finally {
            signal.countDown();
        }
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
