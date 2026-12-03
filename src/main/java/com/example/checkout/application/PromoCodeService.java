package com.example.checkout.application;

import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoCodeRules;

/**
 * Справочник промокодов: создание и чтение по коду без учёта регистра.
 */
public final class PromoCodeService {

    private final PromoCodeRepository promoCodes;

    public PromoCodeService(PromoCodeRepository promoCodes) {
        this.promoCodes = promoCodes;
    }

    public PromoCode create(CreatePromoCodeCommand command) {
        PromoCode promoCode = PromoCodeParser.parse(command);
        if (!promoCodes.add(promoCode)) {
            throw CheckoutException.conflict("DUPLICATE_CODE", promoCode.code());
        }
        return promoCode;
    }

    public PromoCode get(String rawCode) {
        String normalized = rawCode == null ? "" : PromoCodeRules.normalize(rawCode);
        return promoCodes.find(normalized)
                .orElseThrow(() -> CheckoutException.notFound("promo-code", normalized));
    }
}
