package com.mkstudio.billing.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record GenerateMonthlyBillingResponse(
        String referenceMonth,
        boolean dryRun,
        int eligibleCount,
        int generatedCount,
        int alreadyBilledCount,
        int missingPlanCount,
        long totalAmountCents,
        List<CandidateItem> candidates,
        List<PaymentResponse> generatedPayments
) {
    public record CandidateItem(
            UUID studentId,
            String studentFullName,
            String planName,
            int amountCents,
            LocalDate dueDate
    ) {
    }
}
