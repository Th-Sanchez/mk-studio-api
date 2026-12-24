package com.mkstudio.portal.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StudentVerifyMagicLinkRequest(
        @NotBlank(message = "Token de acesso inválido.")
        @Size(max = 256, message = "Token de acesso inválido.")
        String token
) {
}
