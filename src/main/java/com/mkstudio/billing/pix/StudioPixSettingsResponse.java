package com.mkstudio.billing.pix;

public record StudioPixSettingsResponse(
        String pixKey,
        String pixKeyType,
        String recipientName,
        String city,
        String instructions
) {
}
