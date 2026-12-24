package com.mkstudio.credits.dto;

import com.mkstudio.credits.CreditBucket;
import com.mkstudio.credits.CreditTransactionType;
import com.mkstudio.credits.SessionCreditTransaction;
import java.time.Instant;
import java.util.UUID;

public record CreditTransactionResponse(
        UUID id,
        UUID studentId,
        UUID packageId,
        String packageName,
        UUID sessionId,
        CreditBucket bucket,
        CreditTransactionType transactionType,
        int delta,
        int balanceAfter,
        String reason,
        String createdByName,
        Instant createdAt
) {
    public static CreditTransactionResponse from(SessionCreditTransaction tx) {
        return new CreditTransactionResponse(
                tx.getId(),
                tx.getStudent().getId(),
                tx.getSessionPackage() != null ? tx.getSessionPackage().getId() : null,
                tx.getSessionPackage() != null ? tx.getSessionPackage().getName() : null,
                tx.getSession() != null ? tx.getSession().getId() : null,
                tx.getBucket(),
                tx.getTransactionType(),
                tx.getDelta(),
                tx.getBalanceAfter(),
                tx.getReason(),
                tx.getCreatedByName(),
                tx.getCreatedAt()
        );
    }
}
