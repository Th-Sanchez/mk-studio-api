package com.mkstudio.billing.dto;

import java.util.List;

public record MonthlyBillingSummaryResponse(
        String referenceMonth,
        long totalCount,
        long paidCount,
        long pendingCount,
        long overdueCount,
        long canceledCount,
        long expectedAmountCents,
        long receivedAmountCents,
        long pendingAmountCents,
        long overdueAmountCents,
        List<PaymentResponse> payments
) {
}
