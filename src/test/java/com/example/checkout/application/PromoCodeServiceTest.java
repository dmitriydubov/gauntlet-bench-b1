package com.example.checkout.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.checkout.adapter.memory.InMemoryPromoCodeRepository;
import com.example.checkout.domain.FixedValue;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.PercentValue;
import com.example.checkout.domain.PromoCode;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class PromoCodeServiceTest {

    private final InMemoryPromoCodeRepository repository = new InMemoryPromoCodeRepository();
    private final PromoCodeService service = new PromoCodeService(repository);

    @Test
    void createsAndReadsPercentAndFixedPromoCodes() {
        PromoCode percent = service.create(new CreatePromoCodeCommand(
                " summer10 ", "PERCENT", "10", "2027-06-01", "2027-08-31", 100, "1000", true));
        assertEquals(new PromoCode("SUMMER10", new PercentValue(10), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 100, 0, Money.parse("1000.00"), true), percent);
        assertEquals(percent, service.get(" Summer10 "));

        PromoCode fixed = service.create(new CreatePromoCodeCommand(
                "welcome500", "FIXED", "99.9", "2027-06-15", "2027-06-15", 1, null, null));
        assertEquals(new PromoCode("WELCOME500", new FixedValue(Money.parse("99.90")), LocalDate.of(2027, 6, 15),
                LocalDate.of(2027, 6, 15), 1, 0, Money.ZERO, true), fixed);
        assertEquals(fixed, service.get("WELCOME500"));
    }

    @Test
    void appliesDefaultsAndExplicitFalseForOptionalFields() {
        PromoCode inactive = service.create(new CreatePromoCodeCommand(
                "OFF1", "PERCENT", "1", "2027-06-01", "2027-06-01", 1, "0", false));
        assertFalse(inactive.active());
        assertEquals(Money.ZERO, inactive.minOrderAmount());

        PromoCode maxPercent = service.create(new CreatePromoCodeCommand(
                "MAX100", "PERCENT", "100", "2028-02-29", "2028-02-29", 1, "0.01", true));
        assertEquals(new PercentValue(100), maxPercent.value());
        assertTrue(maxPercent.active());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "ab1", "123456789012345678901", "AB-12", "AB 12", "ЛЕТО10", "ß12", "ſ123", "ﬃ1",
            "\u0000ab12\u0007"})
    void rejectsInvalidCode(String code) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(validWithCode(code)));
        assertValidation(e, "code");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "percent", "fixed", "BONUS"})
    void rejectsInvalidType(String type) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", type, "10", "2027-06-01", "2027-08-31", 1, "0", true)));
        assertValidation(e, "type");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "101", "-10", "10.5", "010", "+10", " 10 ", "abc"})
    void rejectsInvalidPercentValue(String value) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", value, "2027-06-01", "2027-08-31", 1, "0", true)));
        assertValidation(e, "value");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "0.00", "-0.01", "10.005", "abc"})
    void rejectsInvalidFixedValue(String value) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "FIXED", value, "2027-06-01", "2027-08-31", 1, "0", true)));
        assertValidation(e, "value");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "01.06.2027", "2027-6-1", "2027-02-29", "+10000-01-01"})
    void rejectsInvalidValidFrom(String validFrom) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", validFrom, "2027-08-31", 1, "0", true)));
        assertValidation(e, "validFrom");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "31.08.2027", "2027-04-31", "2027-05-31"})
    void rejectsInvalidOrEarlierValidTo(String validTo) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-06-01", validTo, 1, "0", true)));
        assertValidation(e, "validTo");
    }

    @Test
    void preservesCauseOnParseFailure() {
        CheckoutException dateErr = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-02-29", "2027-08-31", 1, "0", true)));
        assertNotNull(dateErr.getCause());
        CheckoutException moneyErr = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "FIXED", "10.005", "2027-06-01", "2027-08-31", 1, "0", true)));
        assertNotNull(moneyErr.getCause());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1, -5})
    void rejectsInvalidUsageLimit(Integer limit) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-06-01", "2027-08-31", limit, "0", true)));
        assertValidation(e, "usageLimit");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "-0.01", "10.005", "abc"})
    void rejectsInvalidMinOrderAmount(String minOrder) {
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-06-01", "2027-08-31", 1, minOrder, true)));
        assertValidation(e, "minOrderAmount");
    }

    @Test
    void validatesFieldsInTableOrderAndBeforeDuplicateCheck() {
        service.create(validWithCode("EXIST10"));
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("bad", "BAD", "0", "bad", "bad", 0, "-1", true))), "code");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "BAD", "0", "bad", "bad", 0, "-1", true))), "type");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "0", "bad", "bad", 0, "-1", true))), "value");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "bad", "bad", 0, "-1", true))), "validFrom");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-06-01", "2027-05-01", 0, "-1", true))),
                "validTo");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("CODE1", "PERCENT", "10", "2027-06-01", "2027-08-31", 0, "-1", true))),
                "usageLimit");
        assertValidation(assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand("exist10", "PERCENT", "0", "2027-06-01", "2027-08-31", 1, "0", true))),
                "value");
    }

    @Test
    void rejectsDuplicateCodeCaseInsensitivelyWithoutOverwriting() {
        service.create(validWithCode("summer10"));
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.create(
                new CreatePromoCodeCommand(" SUMMER10 ", "PERCENT", "50", "2027-06-01", "2027-08-31", 1, "0", true)));
        assertEquals(CheckoutException.Kind.CONFLICT, e.kind());
        assertEquals("DUPLICATE_CODE", e.code());
        assertEquals("SUMMER10", e.detail());
        assertEquals(new PercentValue(10), service.get("SUMMER10").value());
    }

    @ParameterizedTest
    @MethodSource("missingCodes")
    void throwsNotFoundForMissingPromoCode(String code, String expectedDetail) {
        service.create(validWithCode("SS12"));
        CheckoutException e = assertThrows(CheckoutException.class, () -> service.get(code));
        assertEquals(CheckoutException.Kind.NOT_FOUND, e.kind());
        assertEquals("NOT_FOUND", e.code());
        assertEquals(expectedDetail, e.detail());
    }

    private static Stream<Arguments> missingCodes() {
        return Stream.of(
                Arguments.of(null, "promo-code "),
                Arguments.of("", "promo-code "),
                Arguments.of("   ", "promo-code "),
                Arguments.of("missing10", "promo-code MISSING10"),
                Arguments.of("ß12", "promo-code ß12"));
    }

    @Test
    void inMemoryRepositoryAddsOnlyOnce() {
        PromoCode first = new PromoCode("CODE1", new PercentValue(10), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 1, 0, Money.ZERO, true);
        PromoCode second = new PromoCode("CODE1", new PercentValue(20), LocalDate.of(2027, 6, 1),
                LocalDate.of(2027, 8, 31), 2, 0, Money.ZERO, false);
        assertTrue(repository.add(first));
        assertFalse(repository.add(second));
        assertEquals(first, repository.find("CODE1").orElseThrow());
    }

    private static CreatePromoCodeCommand validWithCode(String code) {
        return new CreatePromoCodeCommand(code, "PERCENT", "10", "2027-06-01", "2027-08-31", 10, "0", true);
    }

    private static void assertValidation(CheckoutException e, String field) {
        assertEquals(CheckoutException.Kind.INVALID, e.kind());
        assertEquals("VALIDATION", e.code());
        assertEquals(field, e.detail());
    }
}
