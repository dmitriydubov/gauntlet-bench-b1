package com.example.checkout.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Правила нормализации и проверки формата кода промокода.
 */
public final class PromoCodeRules {

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z0-9]{4,20}");

    private PromoCodeRules() {
    }

    public static String normalize(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    public static boolean isValidCode(String normalized) {
        return normalized != null && CODE_PATTERN.matcher(normalized).matches();
    }
}
