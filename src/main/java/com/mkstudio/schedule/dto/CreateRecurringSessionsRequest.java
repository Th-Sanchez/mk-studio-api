package com.mkstudio.schedule.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

public record CreateRecurringSessionsRequest(
        @NotNull(message = "Selecione o aluno.")
        UUID studentId,

        UUID instructorId,

        @NotNull(message = "Informe a data inicial.")
        LocalDate startDate,

        @NotEmpty(message = "Selecione ao menos um dia da semana.")
        Set<DayOfWeek> daysOfWeek,

        @NotNull(message = "Informe a quantidade de semanas.")
        @Min(value = 1, message = "A recorrência deve ter ao menos 1 semana.")
        @Max(value = 16, message = "A recorrência pode ter no máximo 16 semanas.")
        Integer weeks,

        @NotNull(message = "Informe o horário de início.")
        LocalTime startTime,

        @NotNull(message = "Informe o horário de término.")
        LocalTime endTime,

        Boolean skipConflicts,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
