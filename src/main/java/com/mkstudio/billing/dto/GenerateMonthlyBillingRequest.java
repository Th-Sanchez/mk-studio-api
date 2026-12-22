package com.mkstudio.billing.dto;

public record GenerateMonthlyBillingRequest(
        String referenceMonth,
        Boolean dryRun
) {
}
