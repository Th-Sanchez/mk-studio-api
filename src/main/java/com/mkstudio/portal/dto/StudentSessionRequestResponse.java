package com.mkstudio.portal.dto;

import com.mkstudio.portal.StudentSessionRequest;
import com.mkstudio.portal.StudentSessionRequestStatus;
import com.mkstudio.portal.StudentSessionRequestType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record StudentSessionRequestResponse(
        UUID id,
        UUID sessionId,
        StudentSessionRequestType requestType,
        StudentSessionRequestStatus status,
        String reason,
        LocalDate preferredDate,
        String preferredTime,
        Instant createdAt
) {
    public static StudentSessionRequestResponse from(StudentSessionRequest request) {
        return new StudentSessionRequestResponse(
                request.getId(),
                request.getSession().getId(),
                request.getRequestType(),
                request.getStatus(),
                request.getReason(),
                request.getPreferredDate(),
                request.getPreferredTime(),
                request.getCreatedAt()
        );
    }
}
