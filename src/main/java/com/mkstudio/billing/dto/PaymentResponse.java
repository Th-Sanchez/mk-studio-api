package com.mkstudio.billing.dto;

import com.mkstudio.billing.PaymentMethod;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PaymentResponse(
        UUID id,
        UUID studentId,
        String studentFullName,
        String studentPhone,
        String description,
        String referenceMonth,
        int amountCents,
        LocalDate dueDate,
        PaymentStatus status,
        boolean overdue,
        PaymentMethod paymentMethod,
        Instant paidAt,
        String notes,
        String createdByName,
        Instant createdAt,
        Instant updatedAt,
        String pixTxid,
        String pixCopyPaste,
        String pixQrCodeDataUrl
) {
    public static PaymentResponse from(StudentPayment payment, LocalDate today) {
        boolean isOverdue = payment.getStatus() == PaymentStatus.PENDING
                && payment.getDueDate().isBefore(today);
        return new PaymentResponse(
                payment.getId(),
                payment.getStudent().getId(),
                payment.getStudent().getFullName(),
                payment.getStudent().getPhone(),
                payment.getDescription(),
                payment.getReferenceMonth(),
                payment.getAmountCents(),
                payment.getDueDate(),
                payment.getStatus(),
                isOverdue,
                payment.getPaymentMethod(),
                payment.getPaidAt(),
                payment.getNotes(),
                payment.getCreatedByName(),
                payment.getCreatedAt(),
                payment.getUpdatedAt(),
                payment.getPixTxid(),
                payment.getPixCopyPaste(),
                payment.getPixQrCodeDataUrl()
        );
    }
}
