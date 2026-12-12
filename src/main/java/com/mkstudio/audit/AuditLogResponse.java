package com.mkstudio.audit;

import java.time.Instant;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        AuditAction action,
        UUID studentId,
        UUID anamnesisId,
        UUID actorUserId,
        String actorEmail,
        String actorName,
        String actorIp,
        String details,
        Instant createdAt
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getAction(),
                log.getStudentId(),
                log.getAnamnesisId(),
                log.getActorUserId(),
                log.getActorEmail(),
                log.getActorName(),
                log.getActorIp(),
                log.getDetails(),
                log.getCreatedAt()
        );
    }
}
