package com.mkstudio.credits.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CreateSessionPackageRequest(
        @NotBlank(message = "Informe o nome do pacote.")
        @Size(max = 120, message = "O nome do pacote deve ter no máximo 120 caracteres.")
        String name,
        @NotNull(message = "Informe a quantidade de aulas.")
        @Min(value = 1, message = "O pacote deve ter ao menos 1 aula.")
        @Max(value = 500, message = "O pacote pode ter no máximo 500 aulas.")
        Integer totalCredits,
        @Min(value = 1, message = "O valor do pacote deve ser maior que zero.")
        @Max(value = 100_000_000, message = "Valor do pacote inválido.")
        Integer priceCents,
        LocalDate expiresAt,
        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.")
        String notes
) {
}
