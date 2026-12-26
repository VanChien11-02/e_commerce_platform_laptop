package com.laptopstore.common.identity;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {
    private PasswordPolicy() {}

    // Same whitespace as JavaScript String.trim(), including NBSP and BOM.
    private static boolean whitespace(char ch) {
        return Character.isSpaceChar(ch) || (ch >= '\t' && ch <= '\r') || ch == '\uFEFF';
    }

    public static String trim(String value) {
        if (value == null) return null;
        int start = 0;
        int end = value.length();
        while (start < end && whitespace(value.charAt(start))) start++;
        while (end > start && whitespace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    public static boolean fitsBCrypt(String value) {
        return value != null && value.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public static boolean validNewPassword(String value) {
        var trimmed = trim(value);
        return fitsBCrypt(trimmed) && trimmed.codePointCount(0, trimmed.length()) >= 8;
    }
}
