package com.mkstudio.portal.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record StudentWorkoutCompletionResponse(
        UUID id,
        UUID workoutPlanId,
        String divisionLabel,
        String planTitle,
        LocalDate completedDate,
        List<UUID> completedExerciseIds,
        int completedExercisesCount,
        int totalExercisesCount,
        String notes,
        Instant completedAt
) {
}
