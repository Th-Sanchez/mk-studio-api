package com.mkstudio.portal.dto;

public record StudentLoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        StudentPortalProfile student
) {
}
