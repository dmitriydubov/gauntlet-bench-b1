package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PromoCodeDomainTest {

    @Test
    void promoCodeTypeParsesExactNamesOnly() {
        assertEquals(Optional.of(PromoCodeType.PERCENT), PromoCodeType.parse("PERCENT"));
        assertEquals(Optional.of(PromoCodeType.FIXED), PromoCodeType.parse("FIXED"));
        assertEquals(Optional.empty(), PromoCodeType.parse("percent"));
        assertEquals(Optional.empty(), PromoCodeType.parse("fixed"));
        assertEquals(Optional.empty(), PromoCodeType.parse("BONUS"));
        assertEquals(Optional.empty(), PromoCodeType.parse(null));
    }

    @Test
    void promoValuesExposeTypeAndFormattedText() {
        PromoValue percent = new PercentValue(10);
        PromoValue fixed = new FixedValue(Money.parse("99.9"));

        assertEquals(PromoCodeType.PERCENT, PromoValues.typeOf(percent));
        assertEquals("10", PromoValues.format(percent));
        assertEquals(PromoCodeType.FIXED, PromoValues.typeOf(fixed));
        assertEquals("99.90", PromoValues.format(fixed));
    }

    @Test
    void normalizerTrimsAndUppercasesWithRootLocale() {
        assertEquals("SUMMER10", PromoCodeRules.normalize("  summer10  "));
        assertEquals("ITEM", PromoCodeRules.normalize("item"));
        assertEquals("", PromoCodeRules.normalize("   "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB12", "SUMMER2027PROMO12345", "1234", "ABCD"})
    void validNormalizedCodesAreAccepted(String code) {
        assertTrue(PromoCodeRules.isValidCode(code));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "AB1", "SUMMER2027PROMO123456", "AB-12", "AB 12", "ab12", "ЛЕТО10"})
    void invalidNormalizedCodesAreRejected(String code) {
        assertFalse(PromoCodeRules.isValidCode(code));
    }

    @ParameterizedTest
    @NullSource
    void nullCodeIsRejected(String code) {
        assertFalse(PromoCodeRules.isValidCode(code));
    }
}
