package com.example.checkout.application;

import com.example.checkout.domain.FixedValue;
import com.example.checkout.domain.Money;
import com.example.checkout.domain.PercentValue;
import com.example.checkout.domain.PromoCode;
import com.example.checkout.domain.PromoCodeRules;
import com.example.checkout.domain.PromoCodeType;
import com.example.checkout.domain.PromoValue;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Валидация и разбор {@link CreatePromoCodeCommand} в порядке полей контракта API.
 */
final class PromoCodeParser {

    private static final Pattern PERCENT_PATTERN = Pattern.compile("(?:[1-9][0-9]?|100)");
    private static final Pattern ISO_DATE_PATTERN = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private PromoCodeParser() {
    }

    static PromoCode parse(CreatePromoCodeCommand command) {
        String code = parseCode(command.code());
        PromoCodeType type = parseType(command.type());
        PromoValue value = parseValue(type, command.value());
        LocalDate validFrom = parseDate(command.validFrom(), "validFrom");
        LocalDate validTo = parseValidTo(command.validTo(), validFrom);
        int usageLimit = parseUsageLimit(command.usageLimit());
        Money minOrderAmount = parseMinOrderAmount(command.minOrderAmount());
        boolean active = command.active() == null || command.active();
        return new PromoCode(code, value, validFrom, validTo, usageLimit, 0, minOrderAmount, active);
    }

    private static String parseCode(String raw) {
        if (raw == null) {
            throw CheckoutException.invalid("code");
        }
        String normalized = PromoCodeRules.normalize(raw);
        if (!PromoCodeRules.isValidCode(normalized)) {
            throw CheckoutException.invalid("code");
        }
        return normalized;
    }

    private static PromoCodeType parseType(String raw) {
        return PromoCodeType.parse(raw).orElseThrow(() -> CheckoutException.invalid("type"));
    }

    private static PromoValue parseValue(PromoCodeType type, String raw) {
        if (type == PromoCodeType.PERCENT) {
            return parsePercent(raw);
        }
        return parseFixed(raw);
    }

    private static PercentValue parsePercent(String raw) {
        if (raw == null || !PERCENT_PATTERN.matcher(raw).matches()) {
            throw CheckoutException.invalid("value");
        }
        return new PercentValue(Integer.parseInt(raw));
    }

    private static FixedValue parseFixed(String raw) {
        Money amount = parseMoney(raw, "value");
        if (!amount.isPositive()) {
            throw CheckoutException.invalid("value");
        }
        return new FixedValue(amount);
    }

    private static LocalDate parseDate(String raw, String field) {
        if (!isIsoDate(raw)) {
            throw CheckoutException.invalid(field);
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            throw CheckoutException.invalid(field, e);
        }
    }

    private static boolean isIsoDate(String raw) {
        return raw != null && ISO_DATE_PATTERN.matcher(raw).matches();
    }

    private static LocalDate parseValidTo(String raw, LocalDate validFrom) {
        LocalDate validTo = parseDate(raw, "validTo");
        if (validTo.isBefore(validFrom)) {
            throw CheckoutException.invalid("validTo");
        }
        return validTo;
    }

    private static int parseUsageLimit(Integer raw) {
        if (raw == null || raw < 1) {
            throw CheckoutException.invalid("usageLimit");
        }
        return raw;
    }

    private static Money parseMinOrderAmount(String raw) {
        if (raw == null) {
            return Money.ZERO;
        }
        Money amount = parseMoney(raw, "minOrderAmount");
        if (amount.isNegative()) {
            throw CheckoutException.invalid("minOrderAmount");
        }
        return amount;
    }

    private static Money parseMoney(String raw, String field) {
        try {
            return Money.parse(raw);
        } catch (IllegalArgumentException e) {
            throw CheckoutException.invalid(field, e);
        }
    }
}
