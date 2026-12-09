package com.callos.platform.calls;

/**
 * Normalizes phone numbers to E.164 where possible while preserving raw input (DATA-005),
 * and enforces middle-digit masking when organization masking is enabled (CALL-016).
 */
public final class PhoneNumberUtils {

    private PhoneNumberUtils() {}

    public static String normalizeToE164(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String trimmed = rawPhone.trim();
        boolean hasPlus = trimmed.startsWith("+");
        String digitsOnly = trimmed.replaceAll("[^0-9]", "");
        if (digitsOnly.isEmpty()) {
            return null;
        }

        if (hasPlus) {
            if (digitsOnly.length() >= 7 && digitsOnly.length() <= 15 && digitsOnly.charAt(0) != '0') {
                return "+" + digitsOnly;
            }
            return null;
        }

        if (digitsOnly.length() == 10 && digitsOnly.charAt(0) != '0') {
            return "+91" + digitsOnly;
        }
        if (digitsOnly.length() == 11 && digitsOnly.startsWith("0") && digitsOnly.charAt(1) != '0') {
            return "+91" + digitsOnly.substring(1);
        }
        if (digitsOnly.length() == 12 && digitsOnly.startsWith("91") && digitsOnly.charAt(2) != '0') {
            return "+" + digitsOnly;
        }
        return null;
    }

    public static String maskPhoneNumber(String phone) {
        if (phone == null || phone.isBlank()) {
            return "";
        }
        String trimmed = phone.trim();
        int len = trimmed.length();
        if (len <= 4) {
            return "*".repeat(Math.max(1, len - 1)) + trimmed.charAt(len - 1);
        }
        int visibleSuffix = 4;
        return "*".repeat(len - visibleSuffix) + trimmed.substring(len - visibleSuffix);
    }
}
