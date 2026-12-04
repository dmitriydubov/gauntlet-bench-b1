package com.example.checkout.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryOrderIdempotencyStore;
import com.example.checkout.adapter.memory.InMemoryOrderRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.domain.Cart;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.Order;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OrderServiceTest {

    private static final Instant NOW = Instant.parse("2027-07-01T09:30:00Z");

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final InMemoryPromoCodeRepository promoCodes = new InMemoryPromoCodeRepository();
    private final InMemoryOrderRepository orderRepo = new InMemoryOrderRepository();
    private final InMemoryOrderIdempotencyStore idempotencyStore = new InMemoryOrderIdempotencyStore();
    private final AtomicInteger counter = new AtomicInteger();
    private final IdGenerator ids = () -> "id-" + counter.incrementAndGet();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final CartService cartService = new CartService(carts, products, ids);
    private final CartPromoService cartPromoService = new CartPromoService(carts, promoCodes, clock);
    private final PromoCodeService promoCodeService = new PromoCodeService(promoCodes);
    private final OrderService orders = new OrderService(
            orderRepo, idempotencyStore, new OrderAssembler(carts, promoCodes, ids, clock));

    @Test
    void anOrderTakesWhatTheCartHolds() {
        new CatalogService(products).create("TEA-1", "Tea", "120.50", false);
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 2);

        OrderPlacementResult result = orders.place(cart.id(), Optional.empty());
        Order order = result.order();

        assertEquals(OrderPlacementStatus.CREATED, result.status());
        assertEquals(cart.id(), order.cartId());
        assertEquals(cart.lines(), order.lines());
        assertEquals(Money.parse("241.00"), order.subtotal());
        assertEquals(Optional.empty(), order.promoCode());
        assertEquals(Money.ZERO, order.discount());
        assertEquals(Money.parse("241.00"), order.total());
        assertEquals(NOW, order.createdAt());
        assertEquals(order, orders.get(order.id()));
    }

    @Test
    void theSameCartCanBeOrderedAgain() {
        new CatalogService(products).create("TEA-1", "Tea", "1", false);
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        assertNotEquals(
                orders.place(cart.id(), Optional.empty()).order().id(),
                orders.place(cart.id(), Optional.empty()).order().id());
    }

    @Test
    void anEmptyCartCannotBeOrdered() {
        Cart cart = cartService.create();
        CheckoutException e = assertThrows(CheckoutException.class,
                () -> orders.place(cart.id(), Optional.empty()));
        assertEquals(CheckoutException.Kind.UNPROCESSABLE, e.kind());
        assertEquals("EMPTY_CART", e.code());
        assertEquals(cart.id(), e.detail());
    }

    @Test
    void unknownCartsAndOrdersAreNotFound() {
        assertEquals("cart none", assertThrows(CheckoutException.class,
                () -> orders.place("none", Optional.empty())).detail());
        assertEquals("order none", assertThrows(CheckoutException.class, () -> orders.get("none")).detail());
    }

    @Test
    void appliesPromoDiscountCapsAt30PercentIncrementsUsedCountAndLeavesCartUnchanged() {
        CatalogService catalog = new CatalogService(products);
        catalog.create("TEA-1", "Tea", "1000.00", false);
        catalog.create("CUP-1", "Cup", "500.00", true);
        promoCodeService.create(new CreatePromoCodeCommand(
                "FIX500", "FIXED", "500.00", "2027-06-01", "2027-08-31", 2, "500.00", true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        cartService.addItem(cart.id(), "CUP-1", 1);
        cartPromoService.apply(cart.id(), "fix500");

        Order order = orders.place(cart.id(), Optional.empty()).order();

        assertEquals(Money.parse("1500.00"), order.subtotal());
        assertEquals(Optional.of("FIX500"), order.promoCode());
        assertEquals(Money.parse("450.00"), order.discount());
        assertEquals(Money.parse("1050.00"), order.total());
        assertEquals(1, promoCodeService.get("FIX500").usedCount());
        assertEquals(Optional.of("FIX500"), cart.promoCode());
        assertEquals(2, cart.lines().size());
    }

    @Test
    void refusesInapplicablePromoAtOrderTimeWithoutCreatingOrderOrIncrementingUsedCount() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodeService.create(new CreatePromoCodeCommand(
                "SUMMER10", "PERCENT", "10", "2027-06-01", "2027-08-31", 1, "0", true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        cartPromoService.apply(cart.id(), "SUMMER10");

        OrderService expiredService = new OrderService(orderRepo, idempotencyStore,
                new OrderAssembler(carts, promoCodes, ids,
                        Clock.fixed(Instant.parse("2027-08-31T21:00:00Z"), ZoneOffset.UTC)));
        CheckoutException expired = assertThrows(CheckoutException.class,
                () -> expiredService.place(cart.id(), Optional.of("k-exp")));
        assertEquals(CheckoutException.Kind.UNPROCESSABLE, expired.kind());
        assertEquals("PROMO_NOT_APPLICABLE", expired.code());
        assertEquals("EXPIRED", expired.detail());
        assertEquals(0, promoCodeService.get("SUMMER10").usedCount());

        Order created = orders.place(cart.id(), Optional.of("k-exp")).order();
        assertEquals(1, promoCodeService.get("SUMMER10").usedCount());
        assertEquals(created, orders.get(created.id()));

        CheckoutException exhausted = assertThrows(CheckoutException.class,
                () -> orders.place(cart.id(), Optional.of("k-second")));
        assertEquals("PROMO_NOT_APPLICABLE", exhausted.code());
        assertEquals("USAGE_LIMIT_REACHED", exhausted.detail());
        assertEquals(1, promoCodeService.get("SUMMER10").usedCount());
    }

    @Test
    void validatesCartIdBeforeIdempotencyKeyAndEnforcesExactKeyLengthAndFormat() {
        new CatalogService(products).create("TEA-1", "Tea", "100.00", false);
        Cart cart1 = cartService.create();
        cartService.addItem(cart1.id(), "TEA-1", 1);
        Cart cart2 = cartService.create();
        cartService.addItem(cart2.id(), "TEA-1", 1);

        String key64 = " " + "a".repeat(62) + " ";
        String key65 = " " + "a".repeat(63) + " ";
        OrderPlacementResult first = orders.place(cart1.id(), Optional.of(key64));
        assertEquals(OrderPlacementStatus.CREATED, first.status());
        OrderPlacementResult replay = orders.place(cart1.id(), Optional.of(key64));
        assertEquals(OrderPlacementStatus.REPLAYED, replay.status());
        assertEquals(first.order(), replay.order());

        assertValidation(() -> orders.place(null, Optional.of(key64)), "cartId");
        assertValidation(() -> orders.place("   ", Optional.of("")), "cartId");
        assertValidation(() -> orders.place(cart1.id(), Optional.of("")), "idempotencyKey");
        assertValidation(() -> orders.place(cart1.id(), Optional.of("   ")), "idempotencyKey");
        assertValidation(() -> orders.place(cart1.id(), Optional.of(key65)), "idempotencyKey");
        assertValidation(() -> orders.place("missing", Optional.of("")), "idempotencyKey");

        OrderPlacementResult differentTrim = orders.place(cart1.id(), Optional.of("a".repeat(62)));
        assertEquals(OrderPlacementStatus.CREATED, differentTrim.status());
        assertNotEquals(first.order().id(), differentTrim.order().id());

        CheckoutException conflictExisting = assertThrows(CheckoutException.class,
                () -> orders.place(cart2.id(), Optional.of(key64)));
        assertEquals(CheckoutException.Kind.CONFLICT, conflictExisting.kind());
        assertEquals("IDEMPOTENCY_CONFLICT", conflictExisting.code());
        assertEquals(key64, conflictExisting.detail());

        CheckoutException conflictMissing = assertThrows(CheckoutException.class,
                () -> orders.place("missing-cart", Optional.of(key64)));
        assertEquals(CheckoutException.Kind.CONFLICT, conflictMissing.kind());
        assertEquals("IDEMPOTENCY_CONFLICT", conflictMissing.code());
        assertEquals(key64, conflictMissing.detail());
    }

    @Test
    void concurrentOrdersRespectUsageLimitAndConcurrentIdempotentRetriesCreateOnce() throws Exception {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodeService.create(new CreatePromoCodeCommand(
                "RACE5", "PERCENT", "10", "2027-06-01", "2027-08-31", 5, "0", true));
        java.util.List<String> cartIds = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            Cart c = cartService.create();
            cartService.addItem(c.id(), "TEA-1", 1);
            cartPromoService.apply(c.id(), "RACE5");
            cartIds.add(c.id());
        }
        runConcurrentUsageRace(cartIds, 5);
        runConcurrentIdempotencyRace();
    }

    private void runConcurrentUsageRace(java.util.List<String> cartIds, int limit) throws Exception {
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(cartIds.size());
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(cartIds.size());
        try {
            java.util.List<java.util.concurrent.Future<String>> futures = new java.util.ArrayList<>();
            for (String cid : cartIds) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    try {
                        return "OK:" + orders.place(cid, Optional.empty()).order().id();
                    } catch (CheckoutException e) {
                        assertEquals("PROMO_NOT_APPLICABLE", e.code());
                        assertEquals("USAGE_LIMIT_REACHED", e.detail());
                        return "LIMIT";
                    }
                }));
            }
            ready.await();
            go.countDown();
            java.util.Set<String> created = new java.util.HashSet<>();
            int refused = 0;
            for (java.util.concurrent.Future<String> f : futures) {
                String res = f.get();
                if (res.startsWith("OK:")) {
                    created.add(res);
                } else {
                    refused++;
                }
            }
            assertEquals(limit, created.size());
            assertEquals(cartIds.size() - limit, refused);
            assertEquals(limit, promoCodeService.get("RACE5").usedCount());
        } finally {
            pool.shutdownNow();
        }
    }

    private void runConcurrentIdempotencyRace() throws Exception {
        promoCodeService.create(new CreatePromoCodeCommand(
                "IDEMP1", "PERCENT", "10", "2027-06-01", "2027-08-31", 1, "0", true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        cartPromoService.apply(cart.id(), "IDEMP1");
        int threads = 10;
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(threads);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(threads);
        try {
            java.util.List<java.util.concurrent.Future<OrderPlacementResult>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return orders.place(cart.id(), Optional.of("same-key"));
                }));
            }
            ready.await();
            go.countDown();
            int created = 0;
            int replayed = 0;
            java.util.Set<String> orderIds = new java.util.HashSet<>();
            for (java.util.concurrent.Future<OrderPlacementResult> f : futures) {
                OrderPlacementResult r = f.get();
                orderIds.add(r.order().id());
                if (r.status() == OrderPlacementStatus.CREATED) {
                    created++;
                } else {
                    replayed++;
                }
            }
            assertEquals(1, created);
            assertEquals(threads - 1, replayed);
            assertEquals(1, orderIds.size());
            assertEquals(1, promoCodeService.get("IDEMP1").usedCount());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void assertValidation(org.junit.jupiter.api.function.Executable action, String field) {
        CheckoutException e = assertThrows(CheckoutException.class, action);
        assertEquals(CheckoutException.Kind.INVALID, e.kind());
        assertEquals("VALIDATION", e.code());
        assertEquals(field, e.detail());
    }

    @Test
    void usesSingleClockInstantAndKeepsOrderImmutableAfterCartChanges() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        promoCodeService.create(new CreatePromoCodeCommand(
                "EDGE10", "PERCENT", "10", "2027-06-01", "2027-08-31", 5, "0", true));
        Cart cart = cartService.create();
        cartService.addItem(cart.id(), "TEA-1", 1);
        cartPromoService.apply(cart.id(), "EDGE10");

        Instant beforeExpiry = Instant.parse("2027-08-31T20:59:59Z");
        Instant afterExpiry = Instant.parse("2027-08-31T21:00:00Z");
        AtomicInteger ticks = new AtomicInteger();
        Clock stepping = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return ticks.getAndIncrement() == 0 ? beforeExpiry : afterExpiry;
            }
        };
        OrderService steppingOrders = new OrderService(orderRepo, idempotencyStore,
                new OrderAssembler(carts, promoCodes, ids, stepping));

        Order order = steppingOrders.place(cart.id(), Optional.of("k-clock")).order();
        assertEquals(1, ticks.get());
        assertEquals(beforeExpiry, order.createdAt());

        cartService.addItem(cart.id(), "TEA-1", 2);
        cartPromoService.remove(cart.id());
        Order reread = steppingOrders.get(order.id());
        assertEquals(Money.parse("1000.00"), reread.subtotal());
        assertEquals(Optional.of("EDGE10"), reread.promoCode());
        assertEquals(Money.parse("100.00"), reread.discount());
        assertEquals(Money.parse("900.00"), reread.total());
    }

    @Test
    void releasesKeyAfterNotFoundAndEmptyCartRefusals() {
        new CatalogService(products).create("TEA-1", "Tea", "200.00", false);
        assertThrows(CheckoutException.class, () -> orders.place("missing", Optional.of("k-free")));
        Cart cart = cartService.create();
        assertThrows(CheckoutException.class, () -> orders.place(cart.id(), Optional.of("k-free")));

        cartService.addItem(cart.id(), "TEA-1", 1);
        OrderPlacementResult created = orders.place(cart.id(), Optional.of("k-free"));
        assertEquals(OrderPlacementStatus.CREATED, created.status());
        assertEquals(OrderPlacementStatus.REPLAYED, orders.place(cart.id(), Optional.of("k-free")).status());
    }
}
