package com.mkstudio.student.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record UpdateStudentBillingPlanRequest(
        @Size(max = 120, message = "O nome do plano deve ter no máximo 120 caracteres.")
        String planName,

        @Positive(message = "O valor mensal deve ser maior que zero.")
        Integer monthlyFeeCents,

        @Min(value = 1, message = "O dia de vencimento deve ser entre 1 e 28.")
        @Max(value = 28, message = "O dia de vencimento deve ser entre 1 e 28.")
        Integer billingDueDay
) {
}
