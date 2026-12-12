package com.mkstudio.student.dto;

import com.mkstudio.student.PrimaryGoal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record AnamnesisHistoryItemResponse(
        UUID id,
        PrimaryGoal primaryGoal,
        String primaryGoalOther,
        String secondaryGoal,
        String focusBodyArea,
        String weeklyAvailability,
        int intendedWeeklyFrequency,
        StudentDetailResponse.AssessmentResponse physicalAssessment,
        boolean hasHealthAlerts,
        int healthAlertsCount,
        List<String> healthAlerts,
        String termsVersion,
        Instant signedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
