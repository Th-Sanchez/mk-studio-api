package com.mkstudio.portal.dto;

import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record CompleteWorkoutRequest(
        List<UUID> completedExerciseIds,
        @Size(max = 500, message = "A observação deve ter no máximo 500 caracteres.")
        String notes
) {
}
