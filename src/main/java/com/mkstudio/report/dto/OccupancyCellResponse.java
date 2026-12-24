package com.mkstudio.report.dto;

public record OccupancyCellResponse(
        int dayOfWeek,
        String dayLabel,
        int hour,
        int sessionCount,
        int completedCount,
        int intensityPercent
) {
}
