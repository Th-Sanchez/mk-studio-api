package com.mkstudio.photo.dto;

import com.mkstudio.photo.EvolutionPhotoAngle;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record EvolutionPhotoResponse(
        UUID id,
        UUID studentId,
        LocalDate takenDate,
        EvolutionPhotoAngle angle,
        String notes,
        String contentType,
        long sizeBytes,
        String uploadedByName,
        Instant createdAt,
        String signedUrl,
        Instant signedUrlExpiresAt
) {
}
