package com.mkstudio.report.dto;

public record MonthlyMetricPointResponse(
        String month,
        long expectedCents,
        long receivedCents,
        long overdueCents,
        double delinquencyRatePercent,
        int newStudentsCount,
        int churnedStudentsCount,
        int activeBaseEstimate,
        double churnRatePercent,
        double retentionRatePercent,
        int completedSessionsCount,
        int missedSessionsCount
) {
}
