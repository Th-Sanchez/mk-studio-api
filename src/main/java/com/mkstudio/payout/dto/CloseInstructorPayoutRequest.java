package com.mkstudio.payout.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CloseInstructorPayoutRequest(
        @NotNull(message = "Informe o profissional.")
        UUID instructorId,
        @NotBlank(message = "Informe o mês de referência (YYYY-MM).")
        String referenceMonth,
        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.")
        String notes
) {
}
