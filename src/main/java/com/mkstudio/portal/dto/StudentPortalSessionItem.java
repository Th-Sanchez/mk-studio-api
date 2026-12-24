package com.mkstudio.portal.dto;

import com.mkstudio.schedule.TrainingSessionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record StudentPortalSessionItem(
        UUID id,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        TrainingSessionStatus status,
        String instructorName,
        String notes,
        boolean canRequestChange,
        Instant noticeDeadline,
        StudentSessionRequestResponse activeRequest
) {
}
