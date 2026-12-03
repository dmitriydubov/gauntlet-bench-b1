package com.example.checkout.adapter.web;

import com.example.checkout.application.CreatePromoCodeCommand;
import com.example.checkout.domain.PromoCheckResult;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoInapplicabilityReason;
import com.example.checkout.domain.PromoValues;

/**
 * JSON-представления API промокодов и проверки применимости.
 */
final class PromoViews {

    private PromoViews() {
    }

    static CreatePromoCodeCommand toCommand(CreatePromoCodeRequest request) {
        return new CreatePromoCodeCommand(
                request.code(),
                request.type(),
                request.value(),
                request.validFrom(),
                request.validTo(),
                request.usageLimit(),
                request.minOrderAmount(),
                request.active());
    }

    static PromoCodeView promoCodeView(PromoCode promoCode) {
        return new PromoCodeView(
                promoCode.code(),
                PromoValues.typeOf(promoCode.value()).name(),
                PromoValues.format(promoCode.value()),
                promoCode.validFrom().toString(),
                promoCode.validTo().toString(),
                promoCode.usageLimit(),
                promoCode.usedCount(),
                promoCode.minOrderAmount().toString(),
                promoCode.active());
    }

    static PromoCheckView promoCheckView(PromoCheckResult result) {
        boolean applicable = result.reason().isEmpty();
        String reason = result.reason().map(PromoInapplicabilityReason::name).orElse(null);
        return new PromoCheckView(result.code(), applicable, reason);
    }

    record CreatePromoCodeRequest(
            String code,
            String type,
            String value,
            String validFrom,
            String validTo,
            Integer usageLimit,
            String minOrderAmount,
            Boolean active) {
    }

    record PromoCodeView(
            String code,
            String type,
            String value,
            String validFrom,
            String validTo,
            int usageLimit,
            int usedCount,
            String minOrderAmount,
            boolean active) {
    }

    record PromoCheckView(String code, boolean applicable, String reason) {
    }
}
