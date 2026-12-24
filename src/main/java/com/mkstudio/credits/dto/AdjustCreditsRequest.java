package com.mkstudio.credits.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdjustCreditsRequest(
        @NotNull(message = "Informe a quantidade do ajuste.")
        @Min(value = -100, message = "O ajuste mínimo é -100 créditos.")
        @Max(value = 100, message = "O ajuste máximo é +100 créditos.")
        Integer delta,
        @NotBlank(message = "Informe o motivo do ajuste.")
        @Size(max = 300, message = "O motivo deve ter no máximo 300 caracteres.")
        String reason
) {
}
