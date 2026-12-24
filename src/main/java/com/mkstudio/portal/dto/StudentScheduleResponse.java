package com.mkstudio.portal.dto;

import java.util.List;

public record StudentScheduleResponse(
        int noticeWindowHours,
        int scheduledCount,
        int completedCount,
        int missedCount,
        int attendanceRatePercent,
        List<StudentPortalSessionItem> upcomingSessions,
        List<StudentPortalSessionItem> recentSessions
) {
}
