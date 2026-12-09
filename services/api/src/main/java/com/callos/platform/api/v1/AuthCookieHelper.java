package com.callos.platform.api.v1;

import com.callos.platform.config.AppProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Centralizes HttpOnly refresh-token cookie creation, clearing, and extraction (ADR-002).
 */
@Component
public class AuthCookieHelper {

    public static final String COOKIE_PATH = "/api/v1/auth";

    private final AppProperties properties;

    public AuthCookieHelper(AppProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie buildRefreshCookie(String rawRefreshToken) {
        return ResponseCookie.from(properties.auth().refreshCookieName(), rawRefreshToken)
                .httpOnly(true)
                .secure(properties.auth().cookieSecure())
                .sameSite("Lax")
                .path(COOKIE_PATH)
                .maxAge(Duration.ofSeconds(properties.auth().refreshTokenTtlSeconds()))
                .build();
    }

    public ResponseCookie clearRefreshCookie() {
        return ResponseCookie.from(properties.auth().refreshCookieName(), "")
                .httpOnly(true)
                .secure(properties.auth().cookieSecure())
                .sameSite("Lax")
                .path(COOKIE_PATH)
                .maxAge(0)
                .build();
    }

    public String extractRefreshCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String cookieName = properties.auth().refreshCookieName();
        return Arrays.stream(cookies)
                .filter(c -> cookieName.equals(c.getName()))
                .map(Cookie::getValue)
                .findFirst()
                .orElse(null);
    }
}
