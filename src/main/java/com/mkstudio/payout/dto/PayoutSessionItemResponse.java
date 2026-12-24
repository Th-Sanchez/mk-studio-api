package com.mkstudio.payout.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record PayoutSessionItemResponse(
        UUID sessionId,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        UUID studentId,
        String studentFullName,
        long attributedRevenueCents,
        long payoutCents
) {
}
