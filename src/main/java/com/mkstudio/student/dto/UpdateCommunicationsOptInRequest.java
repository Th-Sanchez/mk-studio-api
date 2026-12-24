package com.mkstudio.student.dto;

import jakarta.validation.constraints.NotNull;

public record UpdateCommunicationsOptInRequest(
        @NotNull(message = "Informe se o aluno aceita receber lembretes automáticos.")
        Boolean optIn
) {
}
