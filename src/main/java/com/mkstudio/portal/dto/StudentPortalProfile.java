package com.mkstudio.portal.dto;

import com.mkstudio.student.Student;
import com.mkstudio.student.StudentStatus;
import java.util.UUID;

public record StudentPortalProfile(
        UUID studentId,
        String fullName,
        String phone,
        String email,
        StudentStatus status,
        String planName,
        Integer monthlyFeeCents,
        Short billingDueDay,
        String role
) {
    public static StudentPortalProfile from(Student student) {
        return new StudentPortalProfile(
                student.getId(),
                student.getFullName(),
                student.getPhone(),
                student.getEmail(),
                student.getStatus(),
                student.getPlanName(),
                student.getMonthlyFeeCents(),
                student.getBillingDueDay(),
                "STUDENT"
        );
    }
}
