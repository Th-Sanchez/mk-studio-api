package com.mkstudio.report.dto;

public record ManagerialReportSummaryResponse(
        long totalExpectedCents,
        long totalReceivedCents,
        long totalPendingCents,
        long totalOverdueCents,
        double collectionRatePercent,
        double delinquencyRatePercent,
        int activeStudentsNow,
        int newStudentsInPeriod,
        int churnedStudentsInPeriod,
        double averageRetentionRatePercent,
        int totalSessionsInPeriod,
        int completedSessionsInPeriod,
        double attendanceRatePercent,
        String peakDayLabel,
        String peakHourSlot
) {
}
