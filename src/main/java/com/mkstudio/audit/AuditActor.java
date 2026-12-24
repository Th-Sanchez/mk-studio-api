package com.mkstudio.audit;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public record AuditActor(
        UUID userId,
        String email,
        String name,
        String ip,
        String userAgent
) {
    public static AuditActor from(Authentication authentication, String ip, String userAgent) {
        if (authentication instanceof JwtAuthenticationToken jwtAuth) {
            Jwt jwt = jwtAuth.getToken();
            return new AuditActor(
                    parseUuidOrNull(jwt.getSubject()),
                    jwt.getClaimAsString("email"),
                    jwt.getClaimAsString("name"),
                    ip,
                    userAgent
            );
        }

        String fallbackEmail = authentication != null ? authentication.getName() : null;
        return new AuditActor(null, fallbackEmail, null, ip, userAgent);
    }

    public static AuditActor system(String name) {
        return new AuditActor(null, "system@mkstudio.local", name, null, null);
    }

    public static AuditActor student(String contact, String fullName, String ip, String userAgent) {
        return new AuditActor(null, contact, fullName, ip, userAgent);
    }

    private static UUID parseUuidOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
