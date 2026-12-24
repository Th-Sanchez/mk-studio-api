package com.mkstudio.workout.dto;

import com.mkstudio.workout.WorkoutExerciseLog;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record WorkoutExerciseLogResponse(
        UUID id,
        UUID workoutExerciseId,
        String exerciseName,
        String divisionLabel,
        LocalDate performedDate,
        Integer setsCompleted,
        String repsPerformed,
        BigDecimal loadKg,
        String notes,
        String recordedByName,
        Instant createdAt
) {
    public static WorkoutExerciseLogResponse from(
            WorkoutExerciseLog log,
            String exerciseName,
            String divisionLabel
    ) {
        return new WorkoutExerciseLogResponse(
                log.getId(),
                log.getWorkoutExercise().getId(),
                exerciseName,
                divisionLabel,
                log.getPerformedDate(),
                log.getSetsCompleted(),
                log.getRepsPerformed(),
                log.getLoadKg(),
                log.getNotes(),
                log.getRecordedByName(),
                log.getCreatedAt()
        );
    }
}
