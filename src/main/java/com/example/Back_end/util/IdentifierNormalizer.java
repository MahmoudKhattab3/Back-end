package com.example.Back_end.util;

import java.util.Locale;

public final class IdentifierNormalizer {
    private IdentifierNormalizer() {
    }

    public static String email(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }

    public static String phone(String value) {
        return value == null ? null : value.trim().replaceAll("[\\s-]", "");
    }

    public static boolean isEmail(String value) {
        return value != null && value.contains("@");
    }
}
