package com.mkstudio.workout.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record WorkoutPlanResponse(
        UUID id,
        UUID studentId,
        String divisionLabel,
        String title,
        String goalNotes,
        boolean active,
        int displayOrder,
        String createdByName,
        Instant createdAt,
        Instant updatedAt,
        List<WorkoutExerciseResponse> exercises
) {
}
