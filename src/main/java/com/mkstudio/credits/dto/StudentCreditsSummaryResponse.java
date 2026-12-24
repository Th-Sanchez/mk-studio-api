package com.mkstudio.credits.dto;

import java.util.List;
import java.util.UUID;

public record StudentCreditsSummaryResponse(
        UUID studentId,
        int packageCreditsRemaining,
        int makeupCreditsRemaining,
        int totalAvailableCredits,
        int activePackagesCount,
        int cancellationNoticeHours,
        List<SessionPackageResponse> packages,
        List<CreditTransactionResponse> transactions
) {
}
