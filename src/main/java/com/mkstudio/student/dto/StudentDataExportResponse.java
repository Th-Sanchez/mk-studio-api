package com.mkstudio.student.dto;

import com.mkstudio.student.Gender;
import com.mkstudio.student.PrimaryGoal;
import com.mkstudio.student.StudentStatus;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record StudentDataExportResponse(
        String schemaVersion,
        String legalBasis,
        Instant exportedAt,
        DataControllerInfo controller,
        StudentPersonalExport student,
        List<AnamnesisExport> anamneses,
        List<TrainingNoteResponse> trainingNotes
) {
    public record DataControllerInfo(
            String name,
            String location
    ) {
    }

    public record StudentPersonalExport(
            UUID id,
            String fullName,
            LocalDate birthDate,
            int age,
            Gender gender,
            String phone,
            String email,
            StudentDetailResponse.AddressResponse address,
            StudentDetailResponse.EmergencyContactResponse emergencyContact,
            StudentStatus status,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record AnamnesisExport(
            UUID id,
            MedicalHistory medicalHistory,
            PhysicalActivityHistory physicalActivityHistory,
            PrimaryGoal primaryGoal,
            String primaryGoalOther,
            String secondaryGoal,
            String focusBodyArea,
            String weeklyAvailability,
            int intendedWeeklyFrequency,
            StudentDetailResponse.AssessmentResponse physicalAssessment,
            boolean hasHealthAlerts,
            int healthAlertsCount,
            List<String> healthAlerts,
            ConsentExport consent,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record ConsentExport(
            String termsVersion,
            boolean termsAccepted,
            boolean lgpdConsentAccepted,
            String signerName,
            String signatureImage,
            Instant signedAt,
            String signerIp,
            String signerUserAgent
    ) {
    }
}
