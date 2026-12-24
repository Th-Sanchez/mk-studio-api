package com.mkstudio.security;

import com.mkstudio.auth.AuthCookieService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Proteção CSRF Double-Submit Cookie para requisições mutantes autenticadas por cookies HttpOnly.
 * Requisições sem cookies de autenticação ou com header Authorization Bearer seguem sem exigência de token CSRF.
 */
public class CsrfProtectionFilter extends OncePerRequestFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SAFE_METHODS.contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (isPublicExemptPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            chain.doFilter(request, response);
            return;
        }

        if (!hasAuthCookie(request)) {
            chain.doFilter(request, response);
            return;
        }

        String cookieToken = extractCookieValue(request, AuthCookieService.CSRF_TOKEN_COOKIE);
        String headerToken = request.getHeader(AuthCookieService.CSRF_HEADER_NAME);

        if (cookieToken == null || headerToken == null || headerToken.isBlank()
                || !MessageDigest.isEqual(
                        cookieToken.getBytes(StandardCharsets.UTF_8),
                        headerToken.trim().getBytes(StandardCharsets.UTF_8)
                )) {
            writeForbidden(response);
            return;
        }

        chain.doFilter(request, response);
    }

    private static boolean isPublicExemptPath(String path) {
        return path.equals("/api/health")
                || path.startsWith("/api/public/")
                || path.equals("/api/auth/login")
                || path.equals("/api/auth/forgot-password")
                || path.equals("/api/auth/reset-password")
                || path.equals("/api/student/auth/request-otp")
                || path.equals("/api/student/auth/verify-otp")
                || path.equals("/api/student/auth/verify-magic-link");
    }

    private static boolean hasAuthCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if ((AuthCookieService.ACCESS_TOKEN_COOKIE.equals(cookie.getName())
                    || AuthCookieService.REFRESH_TOKEN_COOKIE.equals(cookie.getName())
                    || AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE.equals(cookie.getName())
                    || AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE.equals(cookie.getName()))
                    && cookie.getValue() != null
                    && !cookie.getValue().isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static String extractCookieValue(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue().trim();
            }
        }
        return null;
    }

    private static void writeForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        String body = "{\"timestamp\":\"" + Instant.now() + "\","
                + "\"status\":403,"
                + "\"error\":\"Forbidden\","
                + "\"message\":\"Falha na validação CSRF. Recarregue a página e tente novamente.\"}";
        response.getWriter().write(body);
    }
}
