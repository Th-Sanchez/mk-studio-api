package com.mkstudio.retention.dto;

import java.time.Instant;
import java.util.UUID;

public record RetentionCandidateResponse(
        UUID studentId,
        String fullName,
        Instant inactivatedAt,
        long daysInactive
) {
}
