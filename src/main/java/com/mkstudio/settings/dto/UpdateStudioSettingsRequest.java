package com.mkstudio.settings.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

public record UpdateStudioSettingsRequest(
        @NotBlank(message = "Informe o nome do estúdio.")
        @Size(max = 120, message = "O nome do estúdio deve ter no máximo 120 caracteres.")
        String studioName,
        @NotNull(message = "Informe o horário de abertura.")
        LocalTime openingTime,
        @NotNull(message = "Informe o horário de fechamento.")
        LocalTime closingTime,
        @NotNull(message = "Informe a duração padrão da sessão.")
        @Min(value = 15, message = "A duração mínima da sessão é 15 minutos.")
        @Max(value = 240, message = "A duração máxima da sessão é 240 minutos.")
        Integer defaultSessionDurationMinutes,
        @NotEmpty(message = "Selecione ao menos um dia de funcionamento.")
        List<DayOfWeek> operatingDays,
        @NotNull(message = "Informe a janela mínima de cancelamento.")
        @Min(value = 0, message = "A janela mínima deve ser zero ou positiva.")
        @Max(value = 168, message = "A janela máxima permitida é 168 horas (7 dias).")
        Integer cancellationNoticeHours,
        @NotNull(message = "Informe o prazo de alerta para reavaliação.")
        @Min(value = 7, message = "O prazo mínimo de reavaliação é 7 dias.")
        @Max(value = 365, message = "O prazo máximo de reavaliação é 365 dias.")
        Integer reassessmentDueDays
) {
}
