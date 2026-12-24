package com.mkstudio.portal.dto;

import com.mkstudio.billing.PaymentMethod;
import com.mkstudio.billing.PaymentStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record StudentPortalPaymentResponse(
        UUID id,
        String description,
        String referenceMonth,
        Integer amountCents,
        LocalDate dueDate,
        PaymentStatus status,
        boolean overdue,
        Instant paidAt,
        PaymentMethod paymentMethod,
        String receiptCode,
        String pixPayload,
        String pixQrCodeDataUrl
) {
}
