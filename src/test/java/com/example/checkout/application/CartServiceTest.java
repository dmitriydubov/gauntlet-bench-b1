package com.example.checkout.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.domain.Cart;
import com.example.checkout.domain.CartLine;
import com.example.checkout.domain.CartSnapshot;
import com.example.checkout.domain.Money;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CartServiceTest {

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final AtomicInteger counter = new AtomicInteger();
    private final CartService service = new CartService(carts, products, () -> "cart-" + counter.incrementAndGet());

    @Test
    void aNewCartIsEmptyAndKept() {
        Cart cart = service.create();
        assertEquals("cart-1", cart.id());
        assertTrue(cart.isEmpty());
        assertSame(cart, service.get("cart-1"));
    }

    @Test
    void productsAreAddedToTheCart() {
        new CatalogService(products).create("TEA-1", "Tea", "120.50", false);
        Cart cart = service.create();
        service.addItem(cart.id(), "TEA-1", 2);
        Cart again = service.addItem(cart.id(), "TEA-1", 1);
        assertEquals(3, again.lines().get(0).quantity());
        assertEquals(Money.parse("361.50"), service.get(cart.id()).subtotal());
    }

    @Test
    void anUnknownCartIsNotFound() {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.get("none"));
        assertEquals(CheckoutException.Kind.NOT_FOUND, e.kind());
        assertEquals("cart none", e.detail());
        assertThrows(CheckoutException.class, () -> service.addItem("none", "TEA-1", 1));
    }

    @Test
    void anUnknownProductIsNotFound() {
        Cart cart = service.create();
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.addItem(cart.id(), "NONE", 1));
        assertEquals("product NONE", e.detail());
        assertTrue(service.get(cart.id()).isEmpty());
    }

    @Test
    void addedItemIsSavedToRepository() {
        new CatalogService(products).create("TEA-1", "Tea", "120.50", false);
        CartService persistent = new CartService(new CopyingCartRepository(), products, () -> "cart-copy");
        Cart cart = persistent.create();
        persistent.addItem(cart.id(), "TEA-1", 2);
        Cart reloaded = persistent.get(cart.id());
        assertEquals(1, reloaded.lines().size());
        assertEquals(2, reloaded.lines().get(0).quantity());
        assertEquals(Money.parse("241.00"), reloaded.subtotal());
    }

    private static final class CopyingCartRepository implements CartRepository {

        private final Map<String, CartSnapshot> stored = new HashMap<>();

        @Override
        public void save(Cart cart) {
            stored.put(cart.id(), cart.snapshot());
        }

        @Override
        public Optional<Cart> find(String id) {
            CartSnapshot snapshot = stored.get(id);
            if (snapshot == null) {
                return Optional.empty();
            }
            Cart copy = new Cart(id);
            for (CartLine line : snapshot.lines()) {
                copy.add(line.product(), line.quantity());
            }
            snapshot.promoCode().ifPresent(copy::restorePromoCode);
            return Optional.of(copy);
        }
    }
}
