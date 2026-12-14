package com.mkstudio.billing.dto;

import com.mkstudio.billing.PaymentMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record MarkPaymentPaidRequest(
        @NotNull(message = "Informe a forma de pagamento.")
        PaymentMethod paymentMethod,

        Instant paidAt,

        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
