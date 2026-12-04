package com.example.checkout.acceptance;

import com.example.checkout.application.CartRepository;
import com.example.checkout.application.OrderIdempotencyStore;
import com.example.checkout.application.OrderRepository;
import com.example.checkout.application.ProductCatalog;
import com.example.checkout.application.PromoCodeRepository;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Конфигурация приёмочных тестов: подставляет переключаемые часы и сбрасываемые хранилища.
 */
@TestConfiguration
public class AcceptanceTestConfig {

    @Bean
    ResettableStores resettableStores() {
        return new ResettableStores();
    }

    @Bean
    AcceptanceCartState acceptanceCartState() {
        return new AcceptanceCartState();
    }

    @Bean
    @Primary
    MutableClock acceptanceClock() {
        return new MutableClock();
    }

    @Bean
    @Primary
    ProductCatalog acceptanceProductCatalog(ResettableStores stores) {
        return stores.productCatalog();
    }

    @Bean
    @Primary
    CartRepository acceptanceCartRepository(ResettableStores stores) {
        return stores.cartRepository();
    }

    @Bean
    @Primary
    PromoCodeRepository acceptancePromoCodeRepository(ResettableStores stores) {
        return stores.promoCodeRepository();
    }

    @Bean
    @Primary
    OrderRepository acceptanceOrderRepository(ResettableStores stores) {
        return stores.orderRepository();
    }

    @Bean
    @Primary
    OrderIdempotencyStore acceptanceOrderIdempotencyStore(ResettableStores stores) {
        return stores.orderIdempotencyStore();
    }
}
