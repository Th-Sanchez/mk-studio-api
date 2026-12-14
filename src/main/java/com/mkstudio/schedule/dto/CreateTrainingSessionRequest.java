package com.mkstudio.schedule.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record CreateTrainingSessionRequest(
        @NotNull(message = "Selecione o aluno.")
        UUID studentId,

        UUID instructorId,

        @NotNull(message = "Informe a data da sessão.")
        LocalDate sessionDate,

        @NotNull(message = "Informe o horário de início.")
        LocalTime startTime,

        @NotNull(message = "Informe o horário de término.")
        LocalTime endTime,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
