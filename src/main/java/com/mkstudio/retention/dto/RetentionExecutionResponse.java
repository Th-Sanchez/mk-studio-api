package com.mkstudio.retention.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RetentionExecutionResponse(
        boolean dryRun,
        int inactiveDays,
        Instant cutoffDate,
        long eligibleCount,
        int purgedCount,
        List<UUID> purgedStudentIds,
        Instant executedAt
) {
}
