package com.mkstudio.settings.dto;

import com.mkstudio.settings.StudioPlanTemplate;
import java.time.Instant;
import java.util.UUID;

public record PlanTemplateResponse(
        UUID id,
        String name,
        int monthlyFeeCents,
        int defaultDueDay,
        Integer weeklyFrequency,
        String description,
        boolean active,
        int displayOrder,
        Instant createdAt
) {
    public static PlanTemplateResponse from(StudioPlanTemplate entity) {
        return new PlanTemplateResponse(
                entity.getId(),
                entity.getName(),
                entity.getMonthlyFeeCents(),
                entity.getDefaultDueDay(),
                entity.getWeeklyFrequency() != null ? entity.getWeeklyFrequency().intValue() : null,
                entity.getDescription(),
                entity.isActive(),
                entity.getDisplayOrder(),
                entity.getCreatedAt()
        );
    }
}
