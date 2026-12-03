package com.example.checkout.adapter.web;

import com.example.checkout.adapter.web.ApiViews.AddItemRequest;
import com.example.checkout.adapter.web.ApiViews.ApplyPromoCodeRequest;
import com.example.checkout.adapter.web.ApiViews.CartView;
import com.example.checkout.adapter.web.PromoViews.PromoCheckView;
import com.example.checkout.application.CartPromoService;
import com.example.checkout.application.CartService;
import com.example.checkout.application.CheckoutException;
import com.example.checkout.application.PromoApplicabilityService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/carts")
class CartController {

    private final CartService carts;
    private final PromoApplicabilityService promoApplicability;
    private final CartPromoService cartPromo;

    CartController(CartService carts, PromoApplicabilityService promoApplicability, CartPromoService cartPromo) {
        this.carts = carts;
        this.promoApplicability = promoApplicability;
        this.cartPromo = cartPromo;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CartView create() {
        return ApiViews.cartView(cartPromo.price(carts.create()));
    }

    @PostMapping("/{cartId}/items")
    CartView addItem(@PathVariable String cartId, @RequestBody AddItemRequest request) {
        if (request.quantity() == null) {
            throw CheckoutException.invalid("quantity");
        }
        return ApiViews.cartView(cartPromo.price(carts.addItem(cartId, request.sku(), request.quantity())));
    }

    @GetMapping("/{cartId}")
    CartView get(@PathVariable String cartId) {
        return ApiViews.cartView(cartPromo.price(carts.get(cartId)));
    }

    @PostMapping("/{cartId}/promo-code")
    CartView applyPromo(@PathVariable String cartId, @RequestBody ApplyPromoCodeRequest request) {
        return ApiViews.cartView(cartPromo.apply(cartId, request.code()));
    }

    @DeleteMapping("/{cartId}/promo-code")
    CartView removePromo(@PathVariable String cartId) {
        return ApiViews.cartView(cartPromo.remove(cartId));
    }

    @GetMapping("/{cartId}/promo-check")
    PromoCheckView checkPromo(
            @PathVariable String cartId,
            @RequestParam(name = "code", required = false) String code) {
        return PromoViews.promoCheckView(promoApplicability.check(cartId, code));
    }
}
