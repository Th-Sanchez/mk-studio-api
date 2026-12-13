package com.mkstudio.retention.dto;

import java.time.Instant;
import java.util.List;

public record RetentionPreviewResponse(
        int inactiveDays,
        boolean autoPurgeEnabled,
        int batchSize,
        Instant cutoffDate,
        long eligibleCount,
        List<RetentionCandidateResponse> candidates
) {
}
