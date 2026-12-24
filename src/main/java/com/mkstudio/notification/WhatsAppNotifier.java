package com.mkstudio.notification;

import java.util.UUID;

public interface WhatsAppNotifier {

    void sendStudentRegistrationConfirmation(
            UUID studentId,
            String studentFullName,
            String normalizedStudentPhone
    );

    void sendStudioHealthAlertsNotification(
            UUID studentId,
            String studentFullName,
            int healthAlertsCount
    );

    void sendStudentPortalAccessCode(
            UUID studentId,
            String studentFullName,
            String normalizedStudentPhone,
            String otpCode,
            String magicLinkUrl,
            long expirationMinutes
    );

    boolean sendReminderMessage(
            UUID studentId,
            String normalizedStudentPhone,
            String message,
            String reminderType
    );

    boolean sendStudioInternalAlert(
            UUID studentId,
            String message,
            String alertType
    );
}
