package com.example.checkout.adapter.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryOrderIdempotencyStore;
import com.example.checkout.adapter.memory.InMemoryOrderRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.adapter.web.ApiViews.OrderView;
import com.example.checkout.adapter.web.ApiViews.PlaceOrderRequest;
import com.example.checkout.application.CartPromoService;
import com.example.checkout.application.CartService;
import com.example.checkout.application.CatalogService;
import com.example.checkout.application.CreatePromoCodeCommand;
import com.example.checkout.application.IdGenerator;
import com.example.checkout.application.OrderAssembler;
import com.example.checkout.application.OrderService;
import com.example.checkout.application.PromoCodeService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class OrderWebAdapterTest {

    private final InMemoryProductCatalog products = new InMemoryProductCatalog();
    private final InMemoryCartRepository carts = new InMemoryCartRepository();
    private final InMemoryPromoCodeRepository promoCodes = new InMemoryPromoCodeRepository();
    private final InMemoryOrderRepository orderRepo = new InMemoryOrderRepository();
    private final InMemoryOrderIdempotencyStore idempotencyStore = new InMemoryOrderIdempotencyStore();
    private final AtomicInteger counter = new AtomicInteger();
    private final IdGenerator ids = () -> "id-" + counter.incrementAndGet();
    private final Clock clock = Clock.fixed(Instant.parse("2027-07-01T12:00:00Z"), ZoneOffset.UTC);
    private final CartService cartService = new CartService(carts, products, ids);
    private final CartPromoService cartPromoService = new CartPromoService(carts, promoCodes, clock);
    private final OrderController controller = new OrderController(new OrderService(
            orderRepo, idempotencyStore, new OrderAssembler(carts, promoCodes, ids, clock)));

    @Test
    void returns201OnCreate200OnReplayAndSerializesPromoAndNullPromoFields() {
        new CatalogService(products).create("TEA-1", "Tea", "1000.00", false);
        new PromoCodeService(promoCodes).create(new CreatePromoCodeCommand(
                "SUMMER10", "PERCENT", "10", "2027-06-01", "2027-08-31", 10, "0", true));
        String cartId = cartService.create().id();
        cartService.addItem(cartId, "TEA-1", 1);

        ResponseEntity<OrderView> withoutPromo = controller.place(new PlaceOrderRequest(cartId, null));
        assertEquals(HttpStatus.CREATED, withoutPromo.getStatusCode());
        OrderView plain = withoutPromo.getBody();
        assertEquals("1000.00", plain.subtotal());
        assertNull(plain.promoCode());
        assertEquals("0.00", plain.discount());
        assertEquals("1000.00", plain.total());
        assertEquals(plain, controller.get(plain.id()));

        cartPromoService.apply(cartId, "summer10");
        ResponseEntity<OrderView> created = controller.place(new PlaceOrderRequest(cartId, "idem-1"));
        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals("SUMMER10", created.getBody().promoCode());
        assertEquals("100.00", created.getBody().discount());
        assertEquals("900.00", created.getBody().total());

        ResponseEntity<OrderView> replayed = controller.place(new PlaceOrderRequest(cartId, "idem-1"));
        assertEquals(HttpStatus.OK, replayed.getStatusCode());
        assertEquals(created.getBody(), replayed.getBody());
    }
}
