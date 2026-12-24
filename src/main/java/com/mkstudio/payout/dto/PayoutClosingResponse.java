package com.mkstudio.payout.dto;

import com.mkstudio.payout.InstructorPayoutClosing;
import com.mkstudio.payout.PayoutClosingStatus;
import com.mkstudio.payout.PayoutModel;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PayoutClosingResponse(
        UUID id,
        UUID instructorId,
        String instructorName,
        String referenceMonth,
        PayoutModel payoutModel,
        Integer payoutFixedCents,
        BigDecimal payoutPercentage,
        int completedSessionsCount,
        long baseRevenueCents,
        long totalPayoutCents,
        PayoutClosingStatus status,
        String notes,
        String closedByName,
        String closedByEmail,
        Instant closedAt,
        Instant paidAt,
        String paidByName
) {
    public static PayoutClosingResponse from(InstructorPayoutClosing entity) {
        return new PayoutClosingResponse(
                entity.getId(),
                entity.getInstructor().getId(),
                entity.getInstructorName(),
                entity.getReferenceMonth(),
                entity.getPayoutModel(),
                entity.getPayoutFixedCents(),
                entity.getPayoutPercentage(),
                entity.getCompletedSessionsCount(),
                entity.getBaseRevenueCents(),
                entity.getTotalPayoutCents(),
                entity.getStatus(),
                entity.getNotes(),
                entity.getClosedByName(),
                entity.getClosedByEmail(),
                entity.getClosedAt(),
                entity.getPaidAt(),
                entity.getPaidByName()
        );
    }
}
