package com.mkstudio.billing.dto;

import com.mkstudio.billing.PaymentMethod;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record CreatePaymentRequest(
        @NotNull(message = "Selecione o aluno.")
        UUID studentId,

        @NotBlank(message = "Informe a descrição da cobrança.")
        @Size(max = 150, message = "A descrição deve ter no máximo 150 caracteres.")
        String description,

        @NotBlank(message = "Informe o mês de referência (AAAA-MM).")
        @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Mês de referência inválido (use AAAA-MM).")
        String referenceMonth,

        @NotNull(message = "Informe o valor da cobrança.")
        @Min(value = 1, message = "O valor deve ser maior que zero.")
        @Max(value = 100_000_000, message = "Valor excede o limite permitido.")
        Integer amountCents,

        @NotNull(message = "Informe a data de vencimento.")
        LocalDate dueDate,

        PaymentMethod paymentMethod,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
