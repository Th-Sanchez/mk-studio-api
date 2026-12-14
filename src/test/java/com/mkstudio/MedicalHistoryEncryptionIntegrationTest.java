package com.mkstudio;

import static org.assertj.core.api.Assertions.assertThat;

import com.mkstudio.security.MedicalHistoryJsonConverter;
import com.mkstudio.security.SensitiveDataCrypto;
import com.mkstudio.student.Gender;
import com.mkstudio.student.PrimaryGoal;
import com.mkstudio.student.SleepQuality;
import com.mkstudio.student.StressLevel;
import com.mkstudio.student.StudentService;
import com.mkstudio.student.dto.PublicRegistrationRequest;
import com.mkstudio.student.dto.PublicRegistrationResponse;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import com.mkstudio.student.model.YesNoDetail;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class MedicalHistoryEncryptionIntegrationTest {

    private static final String TEST_KEY_BASE64 = Base64.getEncoder().encodeToString(
            "mk-studio-lgpd-aes256-key-32byte".getBytes(StandardCharsets.UTF_8)
    );

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void registerEncryptionKey(DynamicPropertyRegistry registry) {
        registry.add("app.security.medical-history-encryption-key", () -> TEST_KEY_BASE64);
    }

    @Autowired
    private StudentService studentService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterAll
    static void resetConverter() {
        MedicalHistoryJsonConverter.resetToDefault();
    }

    @Test
    void encryptsMedicalHistoryInPostgresJsonbAndReadsLegacyPlaintextRows() {
        MedicalHistory history = sampleMedicalHistory();
        PublicRegistrationResponse created = studentService.register(
                buildRequest("Paula Ferreira", "11933332222", history),
                "198.51.100.70",
                "EncryptionIntegrationTest"
        );

        String rawDbJson = jdbcTemplate.queryForObject(
                "SELECT medical_history::text FROM student_anamneses WHERE id = ?",
                String.class,
                created.anamnesisId()
        );

        assertThat(rawDbJson).contains(SensitiveDataCrypto.ENVELOPE_MARKER);
        assertThat(rawDbJson).contains(SensitiveDataCrypto.ALGORITHM_VERSION);
        assertThat(rawDbJson).contains(SensitiveDataCrypto.IV_FIELD);
        assertThat(rawDbJson).contains(SensitiveDataCrypto.CIPHERTEXT_FIELD);
        assertThat(rawDbJson).doesNotContain("Joelho direito");
        assertThat(rawDbJson).doesNotContain("Losartana");

        StudentDetailResponse decryptedDetail = studentService.getDetail(created.studentId());
        assertThat(decryptedDetail.latestAnamnesis().medicalHistory().currentConditions().jointProblem().details())
                .isEqualTo("Joelho direito");
        assertThat(decryptedDetail.latestAnamnesis().medicalHistory().medicationsAndCare().medicationsList())
                .isEqualTo("Losartana");

        String legacyPlaintextJson = objectMapper.writeValueAsString(history);
        jdbcTemplate.update(
                "UPDATE student_anamneses SET medical_history = ?::jsonb WHERE id = ?",
                legacyPlaintextJson,
                created.anamnesisId()
        );

        StudentDetailResponse legacyDetail = studentService.getDetail(created.studentId());
        assertThat(legacyDetail.latestAnamnesis().medicalHistory().currentConditions().jointProblem().details())
                .isEqualTo("Joelho direito");
        assertThat(legacyDetail.latestAnamnesis().medicalHistory().medicationsAndCare().medicationsList())
                .isEqualTo("Losartana");
    }

    private static PublicRegistrationRequest buildRequest(String fullName, String phone, MedicalHistory medicalHistory) {
        return new PublicRegistrationRequest(
                new PublicRegistrationRequest.PersonalData(
                        fullName,
                        LocalDate.of(1992, 8, 15),
                        Gender.FEMALE,
                        phone,
                        "paula@exemplo.com",
                        new PublicRegistrationRequest.AddressData(
                                "12970-000", "Rua B", "45", null, "Centro", "Piracaia", "SP"
                        )
                ),
                new PublicRegistrationRequest.EmergencyContact("Marcos", "Irmão", "(11) 3333-4444"),
                medicalHistory,
                new PhysicalActivityHistory(
                        true, "1 ano", true, "Pilates", 2, null, YesNoDetail.no()
                ),
                new PublicRegistrationRequest.GoalsAndExpectations(
                        PrimaryGoal.PHYSICAL_CONDITIONING, null, null, "Lombar", "Noite", 3
                ),
                new PublicRegistrationRequest.PhysicalAssessment(
                        new BigDecimal("60.0"),
                        new BigDecimal("165.0"),
                        new BigDecimal("23.0"),
                        new BigDecimal("25.0"),
                        "120/80",
                        66
                ),
                new PublicRegistrationRequest.ConsentData(
                        "v1",
                        true,
                        true,
                        fullName,
                        "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
                )
        );
    }

    private static MedicalHistory sampleMedicalHistory() {
        return new MedicalHistory(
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
                new MedicalHistory.MedicationsAndCare(true, "Losartana", true, false, YesNoDetail.no(), true)
        );
    }
}
