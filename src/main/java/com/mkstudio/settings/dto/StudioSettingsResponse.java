package com.mkstudio.settings.dto;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

public record StudioSettingsResponse(
        String studioName,
        LocalTime openingTime,
        LocalTime closingTime,
        int defaultSessionDurationMinutes,
        List<DayOfWeek> operatingDays,
        int cancellationNoticeHours,
        int reassessmentDueDays,
        String timezone,
        Instant updatedAt
) {
}
