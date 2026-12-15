package com.mkstudio.auth;

public record PasswordChangeSessionResult(
        AuthMessageResponse message,
        AuthSessionResult session
) {
}
