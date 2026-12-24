package com.mkstudio.payout.dto;

import com.mkstudio.payout.PayoutModel;
import com.mkstudio.user.UserRole;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record InstructorPayoutSummaryResponse(
        UUID instructorId,
        String instructorName,
        String instructorEmail,
        UserRole role,
        boolean active,
        PayoutModel payoutModel,
        Integer payoutFixedCents,
        BigDecimal payoutPercentage,
        int completedSessionsCount,
        int ignoredSessionsCount,
        long baseRevenueCents,
        long totalPayoutCents,
        PayoutClosingResponse closing,
        List<PayoutSessionItemResponse> sessions
) {
}
