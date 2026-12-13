package com.mkstudio.student.dto;

import com.mkstudio.student.StudentTrainingNote;
import com.mkstudio.student.TrainingNoteCategory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TrainingNoteResponse(
        UUID id,
        UUID studentId,
        LocalDate sessionDate,
        TrainingNoteCategory category,
        String title,
        String notes,
        String createdByName,
        Instant createdAt,
        Instant updatedAt
) {
    public static TrainingNoteResponse from(StudentTrainingNote note) {
        return new TrainingNoteResponse(
                note.getId(),
                note.getStudent().getId(),
                note.getSessionDate(),
                note.getCategory(),
                note.getTitle(),
                note.getNotes(),
                note.getCreatedByName(),
                note.getCreatedAt(),
                note.getUpdatedAt()
        );
    }
}
