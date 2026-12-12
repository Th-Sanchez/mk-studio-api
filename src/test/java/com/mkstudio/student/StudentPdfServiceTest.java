package com.mkstudio.student;

import static org.assertj.core.api.Assertions.assertThat;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import com.mkstudio.student.model.YesNoDetail;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudentPdfServiceTest {

    private static final String PNG_1X1_DATA_URL =
            "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";

    private final StudentPdfService pdfService = new StudentPdfService();

    @Test
    void generatesValidPdfContainingStudentAlertsSignatureAndAuditMetadata() throws Exception {
        Student student = buildStudent("Maria Silva", UUID.fromString("12345678-1111-2222-3333-444455556666"));
        StudentAnamnesis anamnesis = buildAnamnesis(student, PNG_1X1_DATA_URL);

        byte[] pdfBytes = pdfService.generateAnamnesisPdf(student, anamnesis);

        assertThat(pdfBytes).isNotEmpty();
        assertThat(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        StringBuilder fullText = new StringBuilder();
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                fullText.append(extractor.getTextFromPage(page)).append('\n');
            }
        }

        String text = fullText.toString();
        assertThat(text).contains("Maria Silva");
        assertThat(text).contains("Joelho direito");
        assertThat(text).contains("203.0.113.42");
        assertThat(text).contains("Reforço lombar");
        assertThat(text).contains("v1");
    }

    @Test
    void handlesNullAnamnesisAndCorruptedSignatureGracefully() throws Exception {
        Student student = buildStudent("Carlos Pereira", UUID.randomUUID());

        byte[] withoutAnamnesis = pdfService.generateAnamnesisPdf(student, null);
        assertThat(new String(withoutAnamnesis, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PdfReader reader = new PdfReader(withoutAnamnesis)) {
            assertThat(new PdfTextExtractor(reader).getTextFromPage(1)).contains("Carlos Pereira");
        }

        StudentAnamnesis badSignature = buildAnamnesis(student, "data:image/png;base64,not-valid-image");
        byte[] withBadSig = pdfService.generateAnamnesisPdf(student, badSignature);
        assertThat(new String(withBadSig, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void buildFilenameProducesAsciiSlug() {
        UUID id = UUID.fromString("abcdef12-0000-0000-0000-000000000000");
        Student student = buildStudent("João da Conceição", id);

        assertThat(pdfService.buildFilename(student)).isEqualTo("anamnese-joao-da-conceicao-abcdef.pdf");
    }

    private static Student buildStudent(String fullName, UUID id) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(fullName);
        student.setBirthDate(LocalDate.of(1992, 8, 15));
        student.setGender(Gender.FEMALE);
        student.setPhone("11987654321");
        student.setEmail("maria@exemplo.com");
        student.setAddressZipCode("12970000");
        student.setAddressStreet("Rua Principal");
        student.setAddressNumber("100");
        student.setAddressNeighborhood("Centro");
        student.setAddressCity("Piracaia");
        student.setAddressState("SP");
        student.setEmergencyContactName("João Silva");
        student.setEmergencyContactRelationship("Cônjuge");
        student.setEmergencyContactPhone("1133334444");
        student.setStatus(StudentStatus.ACTIVE);
        return student;
    }

    private static StudentAnamnesis buildAnamnesis(Student student, String signatureImage) {
        MedicalHistory history = new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), new YesNoDetail(true, "Joelho direito"), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
                ),
                new MedicalHistory.FamilyHistory(false, false, false, YesNoDetail.no(), null),
                new MedicalHistory.LifestyleHabits(
                        false, false, false, SleepQuality.GOOD, new BigDecimal("7.5"), StressLevel.LOW
                ),
                new MedicalHistory.InjuryHistory(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no()
                ),
                new MedicalHistory.MedicationsAndCare(false, null, true, false, YesNoDetail.no(), true)
        );

        StudentAnamnesis anamnesis = new StudentAnamnesis();
        anamnesis.setId(UUID.randomUUID());
        anamnesis.setStudent(student);
        anamnesis.setMedicalHistory(history);
        anamnesis.setPhysicalActivityHistory(new PhysicalActivityHistory(
                true, "2 anos", true, "Musculação", 3, null, YesNoDetail.no()
        ));
        anamnesis.setPrimaryGoal(PrimaryGoal.MUSCLE_HYPERTROPHY);
        anamnesis.setWeeklyAvailability("Seg, Qua e Sex às 18h");
        anamnesis.setIntendedWeeklyFrequency((short) 3);
        anamnesis.setWeightKg(new BigDecimal("64.5"));
        anamnesis.setHeightCm(new BigDecimal("168.0"));
        anamnesis.setBodyFatPercentage(new BigDecimal("21.5"));
        anamnesis.setMuscleMassKg(new BigDecimal("28.4"));
        anamnesis.setBloodPressure("120/80");
        anamnesis.setRestingHeartRate((short) 66);
        anamnesis.setProfessionalNotes("Reforço lombar");
        anamnesis.setHasHealthAlerts(true);
        anamnesis.setHealthAlertsCount((short) 1);
        anamnesis.setTermsVersion("v1");
        anamnesis.setTermsAccepted(true);
        anamnesis.setLgpdConsentAccepted(true);
        anamnesis.setSignerName(student.getFullName());
        anamnesis.setSignatureImage(signatureImage);
        anamnesis.setSignedAt(Instant.parse("2026-12-01T14:30:00Z"));
        anamnesis.setSignerIp("203.0.113.42");
        anamnesis.setSignerUserAgent("Mozilla/5.0 Test");
        return anamnesis;
    }
}
