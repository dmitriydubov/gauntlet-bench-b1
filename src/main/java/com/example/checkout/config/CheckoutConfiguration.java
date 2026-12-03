package com.example.checkout.config;

import com.example.checkout.adapter.memory.InMemoryCartRepository;
import com.example.checkout.adapter.memory.InMemoryOrderRepository;
import com.example.checkout.adapter.memory.InMemoryProductCatalog;
import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.application.CartPromoService;
import com.example.checkout.application.CartRepository;
import com.example.checkout.application.CartService;
import com.example.checkout.application.CatalogService;
import com.example.checkout.application.IdGenerator;
import com.example.checkout.application.OrderRepository;
import com.example.checkout.application.OrderService;
import com.example.checkout.application.ProductCatalog;
import com.example.checkout.application.PromoApplicabilityService;
import com.example.checkout.application.PromoCodeRepository;
import com.example.checkout.application.PromoCodeService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Сборка приложения: сервисы остаются независимыми от Spring, реализации портов выбираются здесь.
 * Текущее время берётся только из бина {@link Clock}, чтобы тесты могли подменять его.
 */
@Configuration
class CheckoutConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    IdGenerator idGenerator() {
        return () -> UUID.randomUUID().toString();
    }

    @Bean
    ProductCatalog productCatalog() {
        return new InMemoryProductCatalog();
    }

    @Bean
    CartRepository cartRepository() {
        return new InMemoryCartRepository();
    }

    @Bean
    OrderRepository orderRepository() {
        return new InMemoryOrderRepository();
    }

    @Bean
    CatalogService catalogService(ProductCatalog catalog) {
        return new CatalogService(catalog);
    }

    @Bean
    CartService cartService(CartRepository carts, ProductCatalog catalog, IdGenerator ids) {
        return new CartService(carts, catalog, ids);
    }

    @Bean
    OrderService orderService(CartRepository carts, OrderRepository orders, IdGenerator ids, Clock clock) {
        return new OrderService(carts, orders, ids, clock);
    }

    @Bean
    PromoCodeRepository promoCodeRepository() {
        return new InMemoryPromoCodeRepository();
    }

    @Bean
    PromoCodeService promoCodeService(PromoCodeRepository promoCodes) {
        return new PromoCodeService(promoCodes);
    }

    @Bean
    PromoApplicabilityService promoApplicabilityService(
            CartRepository carts, PromoCodeRepository promoCodes, Clock clock) {
        return new PromoApplicabilityService(carts, promoCodes, clock);
    }

    @Bean
    CartPromoService cartPromoService(CartRepository carts, PromoCodeRepository promoCodes, Clock clock) {
        return new CartPromoService(carts, promoCodes, clock);
    }
}
