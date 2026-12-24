package com.mkstudio.payout.dto;

import java.util.List;

public record MonthlyPayoutOverviewResponse(
        String referenceMonth,
        int totalCompletedSessions,
        long totalPayoutCents,
        int closedCount,
        int paidCount,
        List<InstructorPayoutSummaryResponse> instructors
) {
}
