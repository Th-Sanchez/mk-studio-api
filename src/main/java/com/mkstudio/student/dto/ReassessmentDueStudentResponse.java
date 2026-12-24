package com.mkstudio.student.dto;

import java.time.Instant;
import java.util.UUID;

public record ReassessmentDueStudentResponse(
        UUID studentId,
        String fullName,
        String phone,
        Instant lastAssessmentAt,
        long daysSinceLastAssessment,
        int thresholdDays,
        boolean overdue90Days
) {
}
