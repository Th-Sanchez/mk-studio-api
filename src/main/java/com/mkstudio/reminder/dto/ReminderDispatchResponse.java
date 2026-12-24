package com.mkstudio.reminder.dto;

import com.mkstudio.reminder.ReminderChannel;
import com.mkstudio.reminder.ReminderDispatch;
import com.mkstudio.reminder.ReminderDispatchStatus;
import com.mkstudio.reminder.ReminderType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record ReminderDispatchResponse(
        UUID id,
        UUID studentId,
        String studentFullName,
        ReminderType reminderType,
        ReminderChannel channel,
        String recipient,
        LocalDate referenceDate,
        UUID referenceEntityId,
        ReminderDispatchStatus status,
        String messagePreview,
        String errorMessage,
        Instant dispatchedAt
) {
    public static ReminderDispatchResponse from(ReminderDispatch dispatch) {
        return new ReminderDispatchResponse(
                dispatch.getId(),
                dispatch.getStudent().getId(),
                dispatch.getStudent().getFullName(),
                dispatch.getReminderType(),
                dispatch.getChannel(),
                dispatch.getRecipient(),
                dispatch.getReferenceDate(),
                dispatch.getReferenceEntityId(),
                dispatch.getStatus(),
                dispatch.getMessagePreview(),
                dispatch.getErrorMessage(),
                dispatch.getDispatchedAt()
        );
    }
}
