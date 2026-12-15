package com.mkstudio.auth;

public record AuthSessionResult(
        LoginResponse response,
        String refreshToken
) {
}
