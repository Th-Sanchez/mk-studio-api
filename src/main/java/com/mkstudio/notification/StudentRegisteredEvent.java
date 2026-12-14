package com.mkstudio.notification;

import java.util.UUID;

public record StudentRegisteredEvent(
        UUID studentId,
        String studentFullName,
        String normalizedStudentPhone,
        int healthAlertsCount
) {
}
