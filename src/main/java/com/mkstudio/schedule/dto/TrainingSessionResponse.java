package com.mkstudio.schedule.dto;

import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record TrainingSessionResponse(
        UUID id,
        UUID studentId,
        String studentFullName,
        String studentPhone,
        UUID instructorId,
        String instructorName,
        UUID recurrenceGroupId,
        LocalDate sessionDate,
        LocalTime startTime,
        LocalTime endTime,
        TrainingSessionStatus status,
        String notes,
        Instant checkedInAt,
        String createdByName,
        Instant createdAt,
        Instant updatedAt
) {
    public static TrainingSessionResponse from(TrainingSession session) {
        return new TrainingSessionResponse(
                session.getId(),
                session.getStudent().getId(),
                session.getStudent().getFullName(),
                session.getStudent().getPhone(),
                session.getInstructorId(),
                session.getInstructorName(),
                session.getRecurrenceGroupId(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getStatus(),
                session.getNotes(),
                session.getCheckedInAt(),
                session.getCreatedByName(),
                session.getCreatedAt(),
                session.getUpdatedAt()
        );
    }
}
