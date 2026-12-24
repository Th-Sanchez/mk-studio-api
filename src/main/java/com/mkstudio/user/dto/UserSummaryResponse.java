package com.mkstudio.user.dto;

import com.mkstudio.payout.PayoutModel;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRole;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record UserSummaryResponse(
        UUID id,
        String name,
        String email,
        UserRole role,
        boolean active,
        Instant createdAt,
        PayoutModel payoutModel,
        Integer payoutFixedCents,
        BigDecimal payoutPercentage
) {
    public UserSummaryResponse(
            UUID id,
            String name,
            String email,
            UserRole role,
            boolean active,
            Instant createdAt
    ) {
        this(id, name, email, role, active, createdAt, PayoutModel.NONE, null, null);
    }

    public static UserSummaryResponse from(User user) {
        return new UserSummaryResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                user.getCreatedAt(),
                user.getPayoutModel() != null ? user.getPayoutModel() : PayoutModel.NONE,
                user.getPayoutFixedCents(),
                user.getPayoutPercentage()
        );
    }
}
