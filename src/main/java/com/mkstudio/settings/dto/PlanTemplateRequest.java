package com.mkstudio.settings.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PlanTemplateRequest(
        @NotBlank(message = "Informe o nome do plano.")
        @Size(max = 120, message = "O nome do plano deve ter no máximo 120 caracteres.")
        String name,
        @NotNull(message = "Informe o valor mensal do plano.")
        @Min(value = 1, message = "O valor mensal deve ser maior que zero.")
        @Max(value = 100_000_000, message = "Valor mensal inválido.")
        Integer monthlyFeeCents,
        @NotNull(message = "Informe o dia de vencimento padrão.")
        @Min(value = 1, message = "O dia de vencimento deve estar entre 1 e 28.")
        @Max(value = 28, message = "O dia de vencimento deve estar entre 1 e 28.")
        Integer defaultDueDay,
        @Min(value = 1, message = "A frequência semanal deve estar entre 1 e 7.")
        @Max(value = 7, message = "A frequência semanal deve estar entre 1 e 7.")
        Integer weeklyFrequency,
        @Size(max = 300, message = "A descrição deve ter no máximo 300 caracteres.")
        String description,
        Boolean active,
        Integer displayOrder
) {
}
