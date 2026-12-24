package com.mkstudio.reminder.dto;

import java.time.LocalDate;
import java.util.UUID;

public record ChurnRiskStudentResponse(
        UUID studentId,
        String fullName,
        String phone,
        LocalDate lastCompletedSessionDate,
        long daysWithoutAttendance,
        boolean hasUpcomingSession,
        boolean communicationsOptIn
) {
}
