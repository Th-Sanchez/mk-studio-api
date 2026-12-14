package com.mkstudio.schedule.dto;

import java.util.List;

public record StudentAttendanceSummaryResponse(
        long scheduledCount,
        long completedCount,
        long missedCount,
        long canceledCount,
        double attendanceRatePercent,
        List<TrainingSessionResponse> sessions
) {
}
