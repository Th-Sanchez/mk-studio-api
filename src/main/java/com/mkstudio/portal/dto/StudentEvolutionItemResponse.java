package com.mkstudio.portal.dto;

import com.mkstudio.student.dto.BodyPerimetryDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record StudentEvolutionItemResponse(
        UUID id,
        Instant createdAt,
        BigDecimal weightKg,
        BigDecimal heightCm,
        BigDecimal bmi,
        BigDecimal bodyFatPercentage,
        BigDecimal muscleMassKg,
        String bloodPressure,
        Integer restingHeartRate,
        BodyPerimetryDto perimetry
) {
}
