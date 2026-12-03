package com.example.checkout.adapter.web;

import com.example.checkout.adapter.web.PromoViews.CreatePromoCodeRequest;
import com.example.checkout.adapter.web.PromoViews.PromoCodeView;
import com.example.checkout.application.PromoCodeService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP API справочника промокодов.
 */
@RestController
@RequestMapping("/api/promo-codes")
class PromoCodeController {

    private final PromoCodeService promoCodes;

    PromoCodeController(PromoCodeService promoCodes) {
        this.promoCodes = promoCodes;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    PromoCodeView create(@RequestBody CreatePromoCodeRequest request) {
        return PromoViews.promoCodeView(promoCodes.create(PromoViews.toCommand(request)));
    }

    @GetMapping("/{code}")
    PromoCodeView get(@PathVariable String code) {
        return PromoViews.promoCodeView(promoCodes.get(code));
    }
}
