package com.example.checkout.adapter.web;

import com.example.checkout.adapter.web.PromoViews.PromoCheckView;
import com.example.checkout.domain.CartLine;
import com.example.checkout.domain.CartPricing;
import com.example.checkout.domain.CartSnapshot;
import com.example.checkout.domain.Order;
import com.example.checkout.domain.Product;
import java.util.List;

/**
 * JSON-представления HTTP API. Суммы передаются строками с двумя знаками после точки, время — ISO-8601 в UTC.
 */
final class ApiViews {

    private ApiViews() {
    }

    static CartView cartView(CartPricing pricing) {
        CartSnapshot cart = pricing.cart();
        PromoCheckView promo = pricing.promo().map(PromoViews::promoCheckView).orElse(null);
        return new CartView(cart.id(), LineView.of(cart.lines()), cart.subtotal().toString(),
                cart.eligibleSubtotal().toString(), promo, pricing.discount().toString(), pricing.total().toString());
    }

    static OrderView orderView(Order order) {
        return new OrderView(
                order.id(),
                order.cartId(),
                LineView.of(order.lines()),
                order.subtotal().toString(),
                order.promoCode().orElse(null),
                order.discount().toString(),
                order.total().toString(),
                order.createdAt().toString());
    }

    record ProductRequest(String sku, String name, String price, Boolean promotional) {
    }

    record ProductView(String sku, String name, String price, boolean promotional) {

        static ProductView of(Product product) {
            return new ProductView(product.sku(), product.name(), product.price().toString(), product.promotional());
        }
    }

    record AddItemRequest(String sku, Integer quantity) {
    }

    record ApplyPromoCodeRequest(String code) {
    }

    record LineView(String sku, String name, String price, int quantity, String total, boolean promotional) {

        static LineView of(CartLine line) {
            Product product = line.product();
            return new LineView(product.sku(), product.name(), product.price().toString(), line.quantity(),
                    line.total().toString(), product.promotional());
        }

        static List<LineView> of(List<CartLine> lines) {
            return lines.stream().map(LineView::of).toList();
        }
    }

    record CartView(
            String id,
            List<LineView> items,
            String subtotal,
            String eligibleSubtotal,
            PromoCheckView promo,
            String discount,
            String total) {
    }

    record PlaceOrderRequest(String cartId, String idempotencyKey) {
    }

    record OrderView(
            String id,
            String cartId,
            List<LineView> items,
            String subtotal,
            String promoCode,
            String discount,
            String total,
            String createdAt) {
    }

    record ErrorView(String error, String detail) {
    }
}
