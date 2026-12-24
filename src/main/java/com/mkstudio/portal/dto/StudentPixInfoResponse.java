package com.mkstudio.portal.dto;

public record StudentPixInfoResponse(
        String pixKey,
        String pixKeyType,
        String recipientName,
        String city,
        String instructions
) {
}
