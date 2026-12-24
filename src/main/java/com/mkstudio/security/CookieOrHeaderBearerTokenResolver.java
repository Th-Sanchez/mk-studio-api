package com.mkstudio.security;

import com.mkstudio.auth.AuthCookieService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * Resolve JWTs enviados via header {@code Authorization: Bearer} ou via cookie HttpOnly isolado por escopo:
 * {@code mk_student_access_token} em {@code /api/student/**} e {@code mk_access_token} nas demais rotas.
 */
public class CookieOrHeaderBearerTokenResolver implements BearerTokenResolver {

    private final DefaultBearerTokenResolver headerResolver = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        String headerToken = headerResolver.resolve(request);
        if (headerToken != null && !headerToken.isBlank()) {
            return headerToken;
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String expectedCookieName = isStudentPortalPath(path)
                ? AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE
                : AuthCookieService.ACCESS_TOKEN_COOKIE;
        for (Cookie cookie : cookies) {
            if (expectedCookieName.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return null;
    }

    private static boolean isStudentPortalPath(String path) {
        return path.equals("/api/student") || path.startsWith("/api/student/");
    }
}
