package com.mkstudio.reminder.dto;

import java.time.LocalDate;

public record ReminderRunSummaryResponse(
        boolean dryRun,
        LocalDate referenceDate,
        int sentCount,
        int skippedOptOutCount,
        int skippedDuplicateCount,
        int failedCount,
        int churnRiskCount
) {
}
