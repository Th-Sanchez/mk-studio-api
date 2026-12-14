package com.mkstudio.schedule.dto;

import com.mkstudio.schedule.TrainingSessionStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAttendanceRequest(
        @NotNull(message = "Informe o status da presença.")
        TrainingSessionStatus status,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
