package com.mkstudio.schedule.dto;

import java.util.List;
import java.util.UUID;

public record SeriesCancellationResponse(
        UUID recurrenceGroupId,
        int canceledCount,
        List<TrainingSessionResponse> sessions
) {
}
