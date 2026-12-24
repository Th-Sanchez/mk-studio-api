package com.mkstudio.portal.dto;

import java.util.List;

public record StudentBillingResponse(
        String planName,
        Integer monthlyFeeCents,
        Short billingDueDay,
        StudentPixInfoResponse pixInfo,
        int pendingCount,
        int overdueCount,
        int paidCount,
        int pendingAmountCents,
        List<StudentPortalPaymentResponse> payments
) {
}
