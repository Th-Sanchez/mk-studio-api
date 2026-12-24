package com.mkstudio.portal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StudentVerifyOtpRequest(
        @NotBlank(message = "Informe seu WhatsApp ou e-mail cadastrado.")
        @Size(max = 160, message = "O contato deve ter no máximo 160 caracteres.")
        String identifier,
        @NotBlank(message = "Informe o código de 6 dígitos.")
        @Pattern(regexp = "^\\d{6}$", message = "Informe o código de 6 dígitos.")
        String code
) {
}
