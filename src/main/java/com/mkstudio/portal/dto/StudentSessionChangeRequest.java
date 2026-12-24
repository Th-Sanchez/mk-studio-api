package com.mkstudio.portal.dto;

import com.mkstudio.portal.StudentSessionRequestType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record StudentSessionChangeRequest(
        @NotNull(message = "Selecione o tipo de solicitação.")
        StudentSessionRequestType requestType,
        @NotBlank(message = "Informe o motivo ou observação.")
        @Size(max = 500, message = "O motivo deve ter no máximo 500 caracteres.")
        String reason,
        LocalDate preferredDate,
        @Size(max = 40, message = "O horário preferido deve ter no máximo 40 caracteres.")
        String preferredTime
) {
}
