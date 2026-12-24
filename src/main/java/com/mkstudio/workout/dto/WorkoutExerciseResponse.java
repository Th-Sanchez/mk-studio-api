package com.mkstudio.workout.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record WorkoutExerciseResponse(
        UUID id,
        int exerciseOrder,
        String name,
        String muscleGroup,
        int setsCount,
        String repsTarget,
        BigDecimal targetLoadKg,
        Integer restSeconds,
        String notes,
        BigDecimal latestLoadKg,
        LocalDate latestPerformedDate,
        BigDecimal previousLoadKg,
        BigDecimal loadDeltaKg,
        long logsCount
) {
}
