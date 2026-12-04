package com.example.checkout.config;

import com.example.checkout.adapter.memory.InMemoryOrderIdempotencyStore;
import com.example.checkout.application.CartRepository;
import com.example.checkout.application.IdGenerator;
import com.example.checkout.application.OrderAssembler;
import com.example.checkout.application.OrderIdempotencyStore;
import com.example.checkout.application.OrderRepository;
import com.example.checkout.application.OrderService;
import com.example.checkout.application.PromoCodeRepository;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Конфигурация бинов оформления заказов и хранилища идемпотентности.
 */
@Configuration
class OrderConfiguration {

    @Bean
    OrderIdempotencyStore orderIdempotencyStore() {
        return new InMemoryOrderIdempotencyStore();
    }

    @Bean
    OrderAssembler orderAssembler(
            CartRepository carts, PromoCodeRepository promoCodes, IdGenerator ids, Clock clock) {
        return new OrderAssembler(carts, promoCodes, ids, clock);
    }

    @Bean
    OrderService orderService(
            OrderRepository orders, OrderIdempotencyStore idempotencyStore, OrderAssembler assembler) {
        return new OrderService(orders, idempotencyStore, assembler);
    }
}
