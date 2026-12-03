package com.example.checkout.domain;

import java.util.regex.Pattern;

/**
 * Правила нормализации (удаление краевых пробелов и перевод ASCII-латиницы в верхний регистр) и проверки формата кода.
 */
public final class PromoCodeRules {

    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z0-9]{4,20}");
    private static final int ASCII_CASE_OFFSET = 'a' - 'A';

    private PromoCodeRules() {
    }

    public static String normalize(String raw) {
        String stripped = raw.strip();
        StringBuilder result = new StringBuilder(stripped.length());
        for (int i = 0; i < stripped.length(); i++) {
            result.append(toAsciiUpper(stripped.charAt(i)));
        }
        return result.toString();
    }

    public static boolean isValidCode(String normalized) {
        return normalized != null && CODE_PATTERN.matcher(normalized).matches();
    }

    private static char toAsciiUpper(char ch) {
        if (ch >= 'a' && ch <= 'z') {
            return (char) (ch - ASCII_CASE_OFFSET);
        }
        return ch;
    }
}
