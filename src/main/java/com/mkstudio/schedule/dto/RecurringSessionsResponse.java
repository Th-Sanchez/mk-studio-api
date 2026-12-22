package com.mkstudio.schedule.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record RecurringSessionsResponse(
        UUID recurrenceGroupId,
        int createdCount,
        int skippedCount,
        List<LocalDate> skippedDates,
        List<TrainingSessionResponse> sessions
) {
}
