package com.example.checkout.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
    void percentAndFixedValuesExposeTypeFormatAndValueEquality() {
        PercentValue p10 = new PercentValue(10);
        PercentValue p20 = new PercentValue(20);
        assertEquals(10, p10.percent());
        assertEquals(PromoCodeType.PERCENT, p10.type());
        assertEquals("10", p10.format());
        assertEquals("10", p10.toString());
        assertEquals(new PercentValue(10), p10);
        assertEquals(new PercentValue(10).hashCode(), p10.hashCode());
        assertNotEquals(p10, p20);
        assertNotEquals(p10.hashCode(), p20.hashCode());
        assertNotEquals(p10, "10");

        FixedValue f1 = new FixedValue(Money.parse("99.9"));
        FixedValue f2 = new FixedValue(Money.parse("100.00"));
        assertEquals(Money.parse("99.90"), f1.amount());
        assertEquals(PromoCodeType.FIXED, f1.type());
        assertEquals("99.90", f1.format());
        assertEquals("99.90", f1.toString());
        assertEquals(new FixedValue(Money.parse("99.90")), f1);
        assertEquals(new FixedValue(Money.parse("99.90")).hashCode(), f1.hashCode());
        assertNotEquals(f1, f2);
        assertNotEquals(f1.hashCode(), f2.hashCode());
        assertNotEquals(f1, p10);
        assertThrows(NullPointerException.class, () -> new FixedValue(null));
    }

    @Test
    void normalizerStripsWhitespaceAndUppercasesAsciiOnly() {
        assertEquals("SUMMER10", PromoCodeRules.normalize("  summer10  "));
        assertEquals("SUMMER10", PromoCodeRules.normalize("\u2000summer10\u2000"));
        assertEquals("`AZ{", PromoCodeRules.normalize("`az{"));
        assertEquals("ß12", PromoCodeRules.normalize("ß12"));
        assertEquals("ﬃ1", PromoCodeRules.normalize("ﬃ1"));
        assertEquals("ſ123", PromoCodeRules.normalize("ſ123"));
        assertEquals("\u0000AB12\u0007", PromoCodeRules.normalize("\u0000ab12\u0007"));
        assertEquals("", PromoCodeRules.normalize("   "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB12", "SUMMER2027PROMO12345", "1234", "ABCD"})
    void validNormalizedCodesAreAccepted(String code) {
        assertTrue(PromoCodeRules.isValidCode(code));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "AB1", "SUMMER2027PROMO123456", "AB-12", "AB 12", "ab12", "ЛЕТО10", "ß12", "ſ123"})
    void invalidNormalizedCodesAreRejected(String code) {
        assertFalse(PromoCodeRules.isValidCode(code));
    }

    @ParameterizedTest
    @NullSource
    void nullCodeIsRejected(String code) {
        assertFalse(PromoCodeRules.isValidCode(code));
    }
}
