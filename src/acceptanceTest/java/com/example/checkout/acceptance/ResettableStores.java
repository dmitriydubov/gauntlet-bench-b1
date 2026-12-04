package com.example.checkout.acceptance;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryOrderIdempotencyStore;
import com.example.checkout.adapter.memory.InMemoryOrderRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.application.CartRepository;
import com.example.checkout.application.OrderIdempotencyStore;
import com.example.checkout.application.OrderPlacementResult;
import com.example.checkout.application.OrderRepository;
import com.example.checkout.application.ProductCatalog;
import com.example.checkout.application.PromoCodeRepository;
import com.example.checkout.domain.Cart;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.Order;
import com.example.checkout.domain.Product;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoUsageReservation;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Обёртки над настоящими in-memory хранилищами, сбрасываемые перед каждым сценарием приёмки.
 */
public final class ResettableStores {

    private final AtomicReference<ProductCatalog> products = new AtomicReference<>(new InMemoryProductCatalog());
    private final AtomicReference<CartRepository> carts = new AtomicReference<>(new InMemoryCartRepository());
    private final AtomicReference<PromoCodeRepository> promoCodes =
            new AtomicReference<>(new InMemoryPromoCodeRepository());
    private final AtomicReference<OrderRepository> orders = new AtomicReference<>(new InMemoryOrderRepository());
    private final AtomicReference<OrderIdempotencyStore> idempotency =
            new AtomicReference<>(new InMemoryOrderIdempotencyStore());

    public void reset() {
        products.set(new InMemoryProductCatalog());
        carts.set(new InMemoryCartRepository());
        promoCodes.set(new InMemoryPromoCodeRepository());
        orders.set(new InMemoryOrderRepository());
        idempotency.set(new InMemoryOrderIdempotencyStore());
    }

    public ProductCatalog productCatalog() {
        return new ProductCatalog() {
            @Override
            public boolean add(Product product) {
                return products.get().add(product);
            }

            @Override
            public Optional<Product> find(String sku) {
                return products.get().find(sku);
            }
        };
    }

    public CartRepository cartRepository() {
        return new CartRepository() {
            @Override
            public void save(Cart cart) {
                carts.get().save(cart);
            }

            @Override
            public Optional<Cart> find(String id) {
                return carts.get().find(id);
            }
        };
    }

    public PromoCodeRepository promoCodeRepository() {
        return new PromoCodeRepository() {
            @Override
            public boolean add(PromoCode promoCode) {
                return promoCodes.get().add(promoCode);
            }

            @Override
            public Optional<PromoCode> find(String code) {
                return promoCodes.get().find(code);
            }

            @Override
            public PromoUsageReservation reserveUsage(String code, Money eligibleSubtotal, Instant now) {
                return promoCodes.get().reserveUsage(code, eligibleSubtotal, now);
            }
        };
    }

    public OrderRepository orderRepository() {
        return new OrderRepository() {
            @Override
            public void save(Order order) {
                orders.get().save(order);
            }

            @Override
            public Optional<Order> find(String id) {
                return orders.get().find(id);
            }
        };
    }

    public OrderIdempotencyStore orderIdempotencyStore() {
        return (String idempotencyKey, String cartId, Supplier<Order> creator) ->
                idempotency.get().execute(idempotencyKey, cartId, creator);
    }
}
