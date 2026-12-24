package com.mkstudio.billing.pix;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StudioPixSettingsRequest(
        @NotBlank(message = "Informe a chave Pix do estúdio.")
        @Size(max = 140, message = "A chave Pix deve ter no máximo 140 caracteres.")
        String pixKey,

        @NotBlank(message = "Selecione o tipo da chave Pix.")
        @Pattern(
                regexp = "^(EMAIL|CPF|CNPJ|PHONE|RANDOM)$",
                message = "Tipo de chave Pix inválido."
        )
        String pixKeyType,

        @NotBlank(message = "Informe o nome do recebedor.")
        @Size(max = 80, message = "O nome do recebedor deve ter no máximo 80 caracteres.")
        String recipientName,

        @NotBlank(message = "Informe a cidade do recebedor.")
        @Size(max = 40, message = "A cidade deve ter no máximo 40 caracteres.")
        String city,

        @Size(max = 300, message = "As instruções devem ter no máximo 300 caracteres.")
        String instructions
) {
}
