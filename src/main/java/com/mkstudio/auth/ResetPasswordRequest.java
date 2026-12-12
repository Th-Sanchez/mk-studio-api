package com.mkstudio.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
        @NotBlank(message = "Token de recuperação inválido.")
        String token,

        @NotBlank(message = "Informe a nova senha.")
        @Size(min = 8, max = 128, message = "A nova senha deve ter entre 8 e 128 caracteres.")
        String newPassword
) {
}
