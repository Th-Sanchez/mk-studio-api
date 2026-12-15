package com.mkstudio.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AuthCookieService {

    public static final String ACCESS_TOKEN_COOKIE = "mk_access_token";
    public static final String REFRESH_TOKEN_COOKIE = "mk_refresh_token";
    public static final String CSRF_TOKEN_COOKIE = "mk_csrf_token";
    public static final String CSRF_HEADER_NAME = "X-XSRF-TOKEN";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final boolean cookieSecure;
    private final String cookieSameSite;
    private final long accessMaxAgeSeconds;
    private final long refreshMaxAgeSeconds;

    public AuthCookieService(
            @Value("${app.security.cookie.secure:false}") boolean cookieSecure,
            @Value("${app.security.cookie.same-site:Lax}") String cookieSameSite,
            @Value("${app.security.jwt-expiration-seconds:900}") long accessMaxAgeSeconds,
            @Value("${app.security.refresh-token-expiration-seconds:604800}") long refreshMaxAgeSeconds
    ) {
        this.cookieSecure = cookieSecure;
        this.cookieSameSite = (cookieSameSite == null || cookieSameSite.isBlank()) ? "Lax" : cookieSameSite.trim();
        this.accessMaxAgeSeconds = Math.max(60L, accessMaxAgeSeconds);
        this.refreshMaxAgeSeconds = Math.max(60L, refreshMaxAgeSeconds);
    }

    public void writeSessionCookies(HttpServletResponse response, String accessToken, String refreshToken) {
        ResponseCookie accessCookie = ResponseCookie.from(ACCESS_TOKEN_COOKIE, accessToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api")
                .maxAge(accessMaxAgeSeconds)
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, refreshToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/auth")
                .maxAge(refreshMaxAgeSeconds)
                .build();

        ResponseCookie csrfCookie = buildCsrfCookie(generateCsrfToken(), refreshMaxAgeSeconds);

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, csrfCookie.toString());
    }

    public void ensureCsrfCookie(HttpServletRequest request, HttpServletResponse response) {
        if (extractCookieValue(request, CSRF_TOKEN_COOKIE).isEmpty()) {
            ResponseCookie csrfCookie = buildCsrfCookie(generateCsrfToken(), refreshMaxAgeSeconds);
            response.addHeader(HttpHeaders.SET_COOKIE, csrfCookie.toString());
        }
    }

    public void clearSessionCookies(HttpServletResponse response) {
        ResponseCookie accessCookie = ResponseCookie.from(ACCESS_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api")
                .maxAge(0)
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from(REFRESH_TOKEN_COOKIE, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/auth")
                .maxAge(0)
                .build();

        ResponseCookie csrfCookie = buildCsrfCookie("", 0);

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, csrfCookie.toString());
    }

    public Optional<String> extractCookieValue(HttpServletRequest request, String name) {
        if (request == null || request.getCookies() == null || name == null) {
            return Optional.empty();
        }
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return Optional.of(cookie.getValue().trim());
            }
        }
        return Optional.empty();
    }

    private ResponseCookie buildCsrfCookie(String value, long maxAgeSeconds) {
        return ResponseCookie.from(CSRF_TOKEN_COOKIE, value)
                .httpOnly(false)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/")
                .maxAge(maxAgeSeconds)
                .build();
    }

    private static String generateCsrfToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
