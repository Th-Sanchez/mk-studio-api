package com.mkstudio.credits.dto;

import com.mkstudio.credits.SessionPackageStatus;
import com.mkstudio.credits.StudentSessionPackage;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record SessionPackageResponse(
        UUID id,
        UUID studentId,
        String name,
        int totalCredits,
        int remainingCredits,
        int usedCredits,
        Integer priceCents,
        LocalDate expiresAt,
        SessionPackageStatus status,
        String notes,
        String createdByName,
        Instant createdAt
) {
    public static SessionPackageResponse from(StudentSessionPackage pkg) {
        return new SessionPackageResponse(
                pkg.getId(),
                pkg.getStudent().getId(),
                pkg.getName(),
                pkg.getTotalCredits(),
                pkg.getRemainingCredits(),
                Math.max(0, pkg.getTotalCredits() - pkg.getRemainingCredits()),
                pkg.getPriceCents(),
                pkg.getExpiresAt(),
                pkg.getStatus(),
                pkg.getNotes(),
                pkg.getCreatedByName(),
                pkg.getCreatedAt()
        );
    }
}
