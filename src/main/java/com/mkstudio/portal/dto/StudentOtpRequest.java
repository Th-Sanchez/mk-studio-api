package com.mkstudio.portal.dto;

import com.mkstudio.portal.StudentAuthChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StudentOtpRequest(
        @NotBlank(message = "Informe seu WhatsApp ou e-mail cadastrado.")
        @Size(max = 160, message = "O contato deve ter no máximo 160 caracteres.")
        String identifier,
        StudentAuthChannel channel
) {
}
