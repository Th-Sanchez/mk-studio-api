package com.mkstudio.portal.dto;

public record StudentSessionResult(
        StudentLoginResponse response,
        String refreshToken
) {
}
