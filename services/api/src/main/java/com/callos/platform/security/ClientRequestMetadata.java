package com.callos.platform.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Extracts sanitized client metadata for audit and rate-limiting use.
 */
public final class ClientRequestMetadata {

    private ClientRequestMetadata() {}

    public static String extractIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String first = forwarded.split(",")[0].trim();
            if (!first.isEmpty()) {
                return truncate(first, 64);
            }
        }
        String remote = request.getRemoteAddr();
        return (remote == null || remote.isBlank()) ? "unknown" : truncate(remote, 64);
    }

    public static String extractUserAgent(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String ua = request.getHeader("User-Agent");
        return (ua == null || ua.isBlank()) ? null : truncate(ua.trim(), 250);
    }

    private static String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
