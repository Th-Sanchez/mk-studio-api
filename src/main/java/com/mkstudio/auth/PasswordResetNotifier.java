package com.mkstudio.auth;

public interface PasswordResetNotifier {

    void sendResetLink(String recipientEmail, String recipientName, String resetUrl, long expirationMinutes);
}
