package com.mkstudio.payout.dto;

import com.mkstudio.payout.PayoutModel;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public record UpdatePayoutRuleRequest(
        @NotNull(message = "Informe o modelo de remuneração.")
        PayoutModel payoutModel,
        @Min(value = 1, message = "O valor fixo por sessão deve ser maior que zero.")
        @Max(value = 100_000_000, message = "Valor fixo inválido.")
        Integer payoutFixedCents,
        @DecimalMin(value = "0.01", message = "O percentual deve ser maior que zero.")
        @DecimalMax(value = "100.00", message = "O percentual deve ser no máximo 100%.")
        BigDecimal payoutPercentage
) {
}
