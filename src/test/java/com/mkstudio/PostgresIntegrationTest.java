package com.mkstudio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.mkstudio.audit.AuditLogRepository;
import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.auth.PasswordResetToken;
import com.mkstudio.auth.PasswordResetTokenRepository;
import jakarta.servlet.http.Cookie;
import com.mkstudio.common.ConflictException;
import com.mkstudio.portal.StudentAuthChallenge;
import com.mkstudio.portal.StudentAuthChallengeRepository;
import com.mkstudio.portal.StudentAuthChannel;
import com.mkstudio.portal.StudentPortalAuthService;
import com.mkstudio.portal.StudentRefreshTokenRepository;
import com.mkstudio.student.Gender;
import com.mkstudio.student.PrimaryGoal;
import com.mkstudio.student.SleepQuality;
import com.mkstudio.student.StressLevel;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentAnamnesis;
import com.mkstudio.student.StudentAnamnesisRepository;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentService;
import com.mkstudio.student.StudentStatus;
import com.mkstudio.student.StudentTrainingNoteRepository;
import com.mkstudio.student.dto.PagedResponse;
import com.mkstudio.student.dto.PublicRegistrationRequest;
import com.mkstudio.student.dto.PublicRegistrationResponse;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.dto.StudentListItemResponse;
import com.mkstudio.student.dto.StudentSummaryCountsResponse;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import com.mkstudio.student.model.YesNoDetail;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import com.mkstudio.user.UserRole;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class PostgresIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StudentService studentService;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private StudentAnamnesisRepository anamnesisRepository;

    @Autowired
    private StudentTrainingNoteRepository trainingNoteRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private StudentAuthChallengeRepository studentAuthChallengeRepository;

    @Autowired
    private StudentRefreshTokenRepository studentRefreshTokenRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        auditLogRepository.deleteAll();
        studentRepository.deleteAll();
    }

    @Test
    void flywayMigrationsAndAdminSeederRunAgainstRealPostgres() throws Exception {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = true ORDER BY installed_rank",
                String.class
        );
        assertThat(versions).contains("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "15", "16", "17", "18", "19", "20");

        String token = loginAsAdmin("198.51.100.10");
        assertThat(token).isNotBlank();
    }

    @Test
    void persistsJsonbAnamnesisAndExecutesSearchAlertAndSummaryQueries() {
        PublicRegistrationResponse maria = studentService.register(
                registrationRequest("Maria Oliveira", "(11) 98765-4321", medicalHistoryWithAlerts()),
                "203.0.113.10",
                "JUnit"
        );
        studentService.updateStatus(maria.studentId(), StudentStatus.ACTIVE);

        studentService.register(
                registrationRequest("João Santos", "(11) 91234-5678", cleanMedicalHistory()),
                "203.0.113.11",
                "JUnit"
        );

        PublicRegistrationResponse ana = studentService.register(
                registrationRequest("Ana Paula", "(11) 97777-8888", medicalHistoryWithAlerts()),
                "203.0.113.12",
                "JUnit"
        );
        studentService.updateStatus(ana.studentId(), StudentStatus.INACTIVE);

        StudentDetailResponse mariaDetail = studentService.getDetail(maria.studentId());
        assertThat(mariaDetail.latestAnamnesis()).isNotNull();
        assertThat(mariaDetail.latestAnamnesis().medicalHistory().currentConditions().jointProblem().details())
                .isEqualTo("Joelho direito");
        assertThat(mariaDetail.latestAnamnesis().medicalHistory().medicationsAndCare().medicationsList())
                .isEqualTo("Losartana");
        assertThat(mariaDetail.latestAnamnesis().physicalActivityHistory().currentActivity())
                .isEqualTo("Musculação");
        assertThat(mariaDetail.latestAnamnesis().hasHealthAlerts()).isTrue();
        assertThat(mariaDetail.latestAnamnesis().healthAlertsCount()).isEqualTo(2);

        StudentSummaryCountsResponse summary = studentService.getSummary();
        assertThat(summary.total()).isEqualTo(3);
        assertThat(summary.newCount()).isEqualTo(1);
        assertThat(summary.activeCount()).isEqualTo(1);
        assertThat(summary.inactiveCount()).isEqualTo(1);
        assertThat(summary.withHealthAlertsCount()).isEqualTo(2);

        PagedResponse<StudentListItemResponse> activeList =
                studentService.list(null, StudentStatus.ACTIVE, false, 0, 20);
        assertThat(activeList.totalElements()).isEqualTo(1);
        assertThat(activeList.content().get(0).fullName()).isEqualTo("Maria Oliveira");

        PagedResponse<StudentListItemResponse> alertsList =
                studentService.list(null, null, true, 0, 20);
        assertThat(alertsList.totalElements()).isEqualTo(2);

        PagedResponse<StudentListItemResponse> nameSearch =
                studentService.list("maria", null, false, 0, 20);
        assertThat(nameSearch.totalElements()).isEqualTo(1);
        assertThat(nameSearch.content().get(0).id()).isEqualTo(maria.studentId());

        PagedResponse<StudentListItemResponse> phoneSearch =
                studentService.list("(11) 91234", null, false, 0, 20);
        assertThat(phoneSearch.totalElements()).isEqualTo(1);
        assertThat(phoneSearch.content().get(0).fullName()).isEqualTo("João Santos");

        PublicRegistrationRequest duplicatePhone =
                registrationRequest("Outra Maria", "11987654321", cleanMedicalHistory());
        assertThatThrownBy(() -> studentService.register(duplicatePhone, "127.0.0.1", "JUnit"))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void latestAnamnesisQueriesUseMostRecentRecordPerStudent() {
        PublicRegistrationResponse created = studentService.register(
                registrationRequest("Carlos Mendes", "(11) 96666-5555", medicalHistoryWithAlerts()),
                "203.0.113.20",
                "JUnit"
        );

        jdbcTemplate.update(
                "UPDATE student_anamneses SET created_at = NOW() - INTERVAL '1 day' WHERE id = ?",
                created.anamnesisId()
        );

        Student student = studentRepository.findById(created.studentId()).orElseThrow();
        StudentAnamnesis newerClean = new StudentAnamnesis();
        newerClean.setStudent(student);
        newerClean.setMedicalHistory(cleanMedicalHistory());
        newerClean.setPhysicalActivityHistory(new PhysicalActivityHistory(
                true, "1 ano", true, "Corrida", 3, null, YesNoDetail.no()
        ));
        newerClean.setPrimaryGoal(PrimaryGoal.PHYSICAL_CONDITIONING);
        newerClean.setWeeklyAvailability("Manhãs");
        newerClean.setIntendedWeeklyFrequency((short) 3);
        newerClean.setHasHealthAlerts(false);
        newerClean.setHealthAlertsCount((short) 0);
        newerClean.setTermsVersion("v1");
        newerClean.setTermsAccepted(true);
        newerClean.setLgpdConsentAccepted(true);
        newerClean.setSignerName("Carlos Mendes");
        newerClean.setSignatureImage("data:image/png;base64,abc");
        newerClean.setSignedAt(Instant.now());
        anamnesisRepository.save(newerClean);

        assertThat(studentService.getSummary().withHealthAlertsCount()).isZero();
        assertThat(studentService.list(null, null, true, 0, 20).totalElements()).isZero();
        StudentDetailResponse detail = studentService.getDetail(created.studentId());
        assertThat(detail.latestAnamnesis()).isNotNull();
        assertThat(detail.latestAnamnesis().hasHealthAlerts()).isFalse();
    }

    @Test
    void endToEndAuthenticatedFlowRecordsAuditLogsThatSurviveStudentDeletion() throws Exception {
        String token = loginAsAdmin("198.51.100.20");
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Fernanda Costa", "(11) 95555-4444", medicalHistoryWithAlerts()),
                "203.0.113.30",
                "JUnit"
        );
        UUID studentId = registered.studentId();

        mockMvc.perform(get("/api/admin/students/{id}", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Fernanda Costa"));

        MvcResult pdfResult = mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andReturn();
        assertThat(pdfResult.getResponse().getContentAsByteArray()).startsWith(new byte[]{'%', 'P', 'D', 'F', '-'});

        mockMvc.perform(patch("/api/admin/students/{id}/status", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content", hasSize(4)))
                .andExpect(jsonPath("$.content[0].action").value("STUDENT_DELETED"))
                .andExpect(jsonPath("$.content[1].action").value("STUDENT_STATUS_UPDATED"))
                .andExpect(jsonPath("$.content[2].action").value("STUDENT_PDF_EXPORTED"))
                .andExpect(jsonPath("$.content[3].action").value("STUDENT_VIEWED"));
    }

    @Test
    void reassessmentCreatesNewAnamnesisRecordPreservingHistoryAndAuditLog() throws Exception {
        String token = loginAsAdmin("198.51.100.30");
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Juliana Rocha", "(11) 94444-3333", cleanMedicalHistory()),
                "203.0.113.40",
                "JUnit"
        );
        UUID studentId = registered.studentId();

        MvcResult createdResult = mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "weightKg": 62.8,
                                  "heightCm": 168.0,
                                  "bodyFatPercentage": 20.5,
                                  "muscleMassKg": 28.9,
                                  "bloodPressure": "118/78",
                                  "restingHeartRate": 64,
                                  "professionalNotes": "Reavaliação de 30 dias"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.latestAnamnesis.physicalAssessment.weightKg").value(62.8))
                .andExpect(jsonPath("$.latestAnamnesis.physicalAssessment.professionalNotes").value("Reavaliação de 30 dias"))
                .andReturn();

        String newAnamnesisId = JsonPath.read(createdResult.getResponse().getContentAsString(), "$.latestAnamnesis.id");
        assertThat(newAnamnesisId).isNotEqualTo(registered.anamnesisId().toString());

        mockMvc.perform(get("/api/admin/students/{id}/anamnesis", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(newAnamnesisId))
                .andExpect(jsonPath("$[0].physicalAssessment.weightKg").value(62.8))
                .andExpect(jsonPath("$[1].id").value(registered.anamnesisId().toString()))
                .andExpect(jsonPath("$[1].physicalAssessment.weightKg").value(65.0));

        mockMvc.perform(get("/api/admin/students/{id}", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latestAnamnesis.id").value(newAnamnesisId));

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.action == 'REASSESSMENT_CREATED')].anamnesisId")
                        .value(org.hamcrest.Matchers.hasItem(newAnamnesisId)));
    }

    @Test
    void passwordChangeAndResetFlowWorksEndToEndAgainstRealPostgres() throws Exception {
        User testUser = new User();
        testUser.setName("Instrutor Teste");
        testUser.setEmail("reset-test@mkstudio.local");
        testUser.setPasswordHash(passwordEncoder.encode("SenhaInicial123"));
        testUser.setRole(UserRole.ADMIN);
        User savedUser = userRepository.save(testUser);

        try {
            MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.40");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"reset-test@mkstudio.local\",\"password\":\"SenhaInicial123\"}"))
                    .andExpect(status().isOk())
                    .andReturn();
            String token = JsonPath.read(loginResult.getResponse().getContentAsString(), "$.accessToken");

            // Troca de senha autenticada
            mockMvc.perform(post("/api/auth/change-password")
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"SenhaInicial123\",\"newPassword\":\"SenhaTrocada456\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Senha alterada com sucesso."));

            // Senha antiga deixa de funcionar e nova passa a funcionar
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.41");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"reset-test@mkstudio.local\",\"password\":\"SenhaInicial123\"}"))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.42");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"reset-test@mkstudio.local\",\"password\":\"SenhaTrocada456\"}"))
                    .andExpect(status().isOk());

            // Solicitação de recuperação cria registro hash na tabela password_reset_tokens
            mockMvc.perform(post("/api/auth/forgot-password")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.43");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"reset-test@mkstudio.local\"}"))
                    .andExpect(status().isOk());

            Integer tokenCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM password_reset_tokens WHERE user_id = ? AND LENGTH(token_hash) = 64",
                    Integer.class,
                    savedUser.getId()
            );
            assertThat(tokenCount).isEqualTo(1);

            // Simula token conhecido recebido por e-mail e executa reset completo
            String rawResetToken = "known-integration-reset-token";
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawResetToken.getBytes(StandardCharsets.UTF_8));
            PasswordResetToken knownToken = new PasswordResetToken();
            knownToken.setUser(savedUser);
            knownToken.setTokenHash(HexFormat.of().formatHex(digest));
            knownToken.setExpiresAt(Instant.now().plusSeconds(1800));
            passwordResetTokenRepository.save(knownToken);

            mockMvc.perform(post("/api/auth/reset-password")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.44");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawResetToken + "\",\"newPassword\":\"SenhaResetada789\"}"))
                    .andExpect(status().isOk());

            // Token usado não pode ser reutilizado
            mockMvc.perform(post("/api/auth/reset-password")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.45");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawResetToken + "\",\"newPassword\":\"OutraSenha999\"}"))
                    .andExpect(status().isBadRequest());

            // Login com a senha redefinida funciona
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.46");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"reset-test@mkstudio.local\",\"password\":\"SenhaResetada789\"}"))
                    .andExpect(status().isOk());
        } finally {
            userRepository.deleteById(savedUser.getId());
        }
    }

    @Test
    void lgpdDataExportReturnsAllAnamnesesAndRecordsAuditLog() throws Exception {
        String token = loginAsAdmin("198.51.100.50");
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Beatriz Lima", "(11) 93333-2222", medicalHistoryWithAlerts()),
                "203.0.113.60",
                "JUnit-Browser"
        );
        UUID studentId = registered.studentId();

        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\":63.2,\"professionalNotes\":\"Reavaliação LGPD\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("dados-titular-")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.schemaVersion").value("1.0"))
                .andExpect(jsonPath("$.student.fullName").value("Beatriz Lima"))
                .andExpect(jsonPath("$.anamneses", hasSize(2)))
                .andExpect(jsonPath("$.anamneses[0].physicalAssessment.weightKg").value(63.2))
                .andExpect(jsonPath("$.anamneses[1].consent.signerIp").value("203.0.113.60"));

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[?(@.action == 'STUDENT_DATA_EXPORTED')].details")
                        .value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.containsString("dados-titular-"))));
    }

    @Test
    void accountLocksAfterConsecutiveFailedLoginsAcrossIpsAndUnlocksOnPasswordReset() throws Exception {
        User testUser = new User();
        testUser.setName("Admin Lockout Teste");
        testUser.setEmail("lockout-test@mkstudio.local");
        testUser.setPasswordHash(passwordEncoder.encode("SenhaForte123"));
        testUser.setRole(UserRole.ADMIN);
        User savedUser = userRepository.save(testUser);

        try {
            // 4 tentativas inválidas em IPs distintos (não aciona rate limit de IP) -> 401
            for (int i = 1; i <= 4; i++) {
                String remoteAddr = "198.51.100." + (60 + i);
                mockMvc.perform(post("/api/auth/login")
                                .with(req -> {
                                    req.setRemoteAddr(remoteAddr);
                                    return req;
                                })
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"email\":\"lockout-test@mkstudio.local\",\"password\":\"Errada123\"}"))
                        .andExpect(status().isUnauthorized());
            }

            // 5a tentativa inválida bloqueia a conta -> 423 Locked com Retry-After
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.65");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"lockout-test@mkstudio.local\",\"password\":\"Errada123\"}"))
                    .andExpect(status().isLocked())
                    .andExpect(header().exists("Retry-After"))
                    .andExpect(jsonPath("$.status").value(423));

            // Mesmo com a senha correta e outro IP, conta permanece bloqueada -> 423
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.66");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"lockout-test@mkstudio.local\",\"password\":\"SenhaForte123\"}"))
                    .andExpect(status().isLocked());

            // Redefinição de senha desbloqueia imediatamente a conta
            String rawResetToken = "lockout-unlock-reset-token";
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(rawResetToken.getBytes(StandardCharsets.UTF_8));
            PasswordResetToken resetToken = new PasswordResetToken();
            resetToken.setUser(savedUser);
            resetToken.setTokenHash(HexFormat.of().formatHex(digest));
            resetToken.setExpiresAt(Instant.now().plusSeconds(1800));
            passwordResetTokenRepository.save(resetToken);

            mockMvc.perform(post("/api/auth/reset-password")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.67");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + rawResetToken + "\",\"newPassword\":\"SenhaNova456\"}"))
                    .andExpect(status().isOk());

            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.68");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"lockout-test@mkstudio.local\",\"password\":\"SenhaNova456\"}"))
                    .andExpect(status().isOk());

            Integer attempts = jdbcTemplate.queryForObject(
                    "SELECT failed_login_attempts FROM users WHERE id = ?",
                    Integer.class,
                    savedUser.getId()
            );
            assertThat(attempts).isZero();
        } finally {
            userRepository.deleteById(savedUser.getId());
        }
    }

    @Test
    void retentionEndpointsPreviewDryRunAndPurgeOnlyExpiredInactiveStudents() throws Exception {
        mockMvc.perform(get("/api/admin/retention/preview"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/retention/execute"))
                .andExpect(status().isUnauthorized());

        PublicRegistrationResponse activeStudent = studentService.register(
                registrationRequest("Aluno Ativo", "11911110001", cleanMedicalHistory()),
                "198.51.100.30",
                "IntegrationTest"
        );
        PublicRegistrationResponse recentInactive = studentService.register(
                registrationRequest("Inativo Recente", "11911110002", cleanMedicalHistory()),
                "198.51.100.30",
                "IntegrationTest"
        );
        PublicRegistrationResponse expiredInactive = studentService.register(
                registrationRequest("Inativo Expirado", "11911110003", cleanMedicalHistory()),
                "198.51.100.30",
                "IntegrationTest"
        );

        studentService.updateStatus(activeStudent.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(recentInactive.studentId(), StudentStatus.INACTIVE);
        studentService.updateStatus(expiredInactive.studentId(), StudentStatus.INACTIVE);

        jdbcTemplate.update(
                "UPDATE students SET inactivated_at = NOW() - INTERVAL '800 days' WHERE id = ?",
                expiredInactive.studentId()
        );

        String token = loginAsAdmin("198.51.100.31");

        mockMvc.perform(get("/api/admin/retention/preview")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inactiveDays").value(730))
                .andExpect(jsonPath("$.autoPurgeEnabled").value(false))
                .andExpect(jsonPath("$.eligibleCount").value(1))
                .andExpect(jsonPath("$.candidates", hasSize(1)))
                .andExpect(jsonPath("$.candidates[0].studentId").value(expiredInactive.studentId().toString()))
                .andExpect(jsonPath("$.candidates[0].fullName").value("Inativo Expirado"));

        mockMvc.perform(post("/api/admin/retention/execute")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.eligibleCount").value(1))
                .andExpect(jsonPath("$.purgedCount").value(0))
                .andExpect(jsonPath("$.purgedStudentIds", hasSize(0)));

        assertThat(studentRepository.existsById(expiredInactive.studentId())).isTrue();

        mockMvc.perform(post("/api/admin/retention/execute")
                        .param("dryRun", "false")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dryRun").value(false))
                .andExpect(jsonPath("$.eligibleCount").value(1))
                .andExpect(jsonPath("$.purgedCount").value(1))
                .andExpect(jsonPath("$.purgedStudentIds", hasSize(1)))
                .andExpect(jsonPath("$.purgedStudentIds[0]").value(expiredInactive.studentId().toString()));

        assertThat(studentRepository.existsById(expiredInactive.studentId())).isFalse();
        assertThat(anamnesisRepository.findAllByStudentIdOrderByCreatedAtDesc(expiredInactive.studentId())).isEmpty();
        assertThat(studentRepository.existsById(activeStudent.studentId())).isTrue();
        assertThat(studentRepository.existsById(recentInactive.studentId())).isTrue();

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", expiredInactive.studentId().toString())
                        .param("action", "STUDENT_RETENTION_PURGED")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].action").value("STUDENT_RETENTION_PURGED"));
    }

    @Test
    void trainingNotesCrudAuditExportAndCascadeDeleteFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Lucas Pereira", "11955551234", cleanMedicalHistory()),
                "198.51.100.40",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();

        mockMvc.perform(get("/api/admin/students/{id}/training-notes", studentId))
                .andExpect(status().isUnauthorized());

        String token = loginAsAdmin("198.51.100.41");

        MvcResult firstCreate = mockMvc.perform(post("/api/admin/students/{id}/training-notes", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sessionDate": "2026-12-05",
                                  "category": "WORKOUT",
                                  "title": "Treino A - Adaptação",
                                  "notes": "Agachamento 3x12 e remada baixa 3x12"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Treino A - Adaptação"))
                .andExpect(jsonPath("$.createdByName").value("Personal MK Studio"))
                .andReturn();
        String firstNoteId = JsonPath.read(firstCreate.getResponse().getContentAsString(), "$.id");

        MvcResult secondCreate = mockMvc.perform(post("/api/admin/students/{id}/training-notes", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sessionDate": "2026-12-12",
                                  "category": "PROGRESSION",
                                  "title": "Evolução de carga",
                                  "notes": "Passou para 30kg no supino"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String secondNoteId = JsonPath.read(secondCreate.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(get("/api/admin/students/{id}/training-notes", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(secondNoteId))
                .andExpect(jsonPath("$[1].id").value(firstNoteId));

        mockMvc.perform(put("/api/admin/students/{id}/training-notes/{noteId}", studentId, firstNoteId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sessionDate": "2026-12-06",
                                  "category": "PAIN_RESTRICTION",
                                  "title": "Ajuste de amplitude no joelho",
                                  "notes": "Evitar flexão acima de 90 graus"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("PAIN_RESTRICTION"))
                .andExpect(jsonPath("$.title").value("Ajuste de amplitude no joelho"));

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainingNotes", hasSize(2)))
                .andExpect(jsonPath("$.trainingNotes[0].title").value("Evolução de carga"));

        mockMvc.perform(delete("/api/admin/students/{id}/training-notes/{noteId}", studentId, secondNoteId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(trainingNoteRepository.findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(studentId))
                .hasSize(1);

        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].action", org.hamcrest.Matchers.hasItems(
                        "TRAINING_NOTE_CREATED",
                        "TRAINING_NOTE_UPDATED",
                        "TRAINING_NOTE_DELETED"
                )));

        mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(trainingNoteRepository.findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(studentId))
                .isEmpty();
    }

    @Test
    void adminManagesInstructorUsersAndRbacEnforcesPermissions() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Renata Alves", "11944445555", cleanMedicalHistory()),
                "198.51.100.50",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String adminToken = loginAsAdmin("198.51.100.51");

        MvcResult createdUserResult = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Camila Instrutora",
                                  "email": "camila.instrutora@mkstudio.local",
                                  "password": "Instrutor123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("INSTRUCTOR"))
                .andExpect(jsonPath("$.active").value(true))
                .andReturn();

        UUID instructorId = UUID.fromString(JsonPath.read(createdUserResult.getResponse().getContentAsString(), "$.id"));

        try {
            mockMvc.perform(get("/api/admin/users")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].email", org.hamcrest.Matchers.hasItems(
                            "admin@mkstudio.local",
                            "camila.instrutora@mkstudio.local"
                    )));

            MvcResult instructorLogin = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.52");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "camila.instrutora@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.role").value("INSTRUCTOR"))
                    .andReturn();
            String instructorToken = JsonPath.read(instructorLogin.getResponse().getContentAsString(), "$.accessToken");

            mockMvc.perform(get("/api/admin/students/summary")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/admin/students/{id}", studentId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Renata Alves"));

            MvcResult noteCreateResult = mockMvc.perform(post("/api/admin/students/{id}/training-notes", studentId)
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "sessionDate": "2026-12-13",
                                      "category": "WORKOUT",
                                      "title": "Treino B - Instrutora",
                                      "notes": "Execução controlada"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.createdByName").value("Camila Instrutora"))
                    .andReturn();
            String noteId = JsonPath.read(noteCreateResult.getResponse().getContentAsString(), "$.id");

            mockMvc.perform(put("/api/admin/students/{id}/training-notes/{noteId}", studentId, noteId)
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "sessionDate": "2026-12-13",
                                      "category": "PROGRESSION",
                                      "title": "Treino B - Evolução",
                                      "notes": "Carga aumentada para 20kg"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.category").value("PROGRESSION"));

            mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch("/api/admin/students/{id}/status", studentId)
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"ACTIVE\"}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete("/api/admin/students/{id}/training-notes/{noteId}", studentId, noteId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/admin/audit-logs")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/admin/users")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch("/api/admin/users/{id}", instructorId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"active\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(false));

            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.53");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "camila.instrutora@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isUnauthorized());
        } finally {
            userRepository.deleteById(instructorId);
        }
    }

    @Test
    void trainingSessionsScheduleAttendanceRbacAndCascadeDeleteFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Bruno Oliveira", "11922223333", cleanMedicalHistory()),
                "198.51.100.60",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String adminToken = loginAsAdmin("198.51.100.61");

        MvcResult instructorCreated = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Instrutor Agenda",
                                  "email": "agenda.inst@mkstudio.local",
                                  "password": "Instrutor123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID instructorId = UUID.fromString(JsonPath.read(instructorCreated.getResponse().getContentAsString(), "$.id"));

        try {
            MvcResult sessionCreated = mockMvc.perform(post("/api/admin/sessions")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "instructorId": "%s",
                                      "sessionDate": "2026-12-16",
                                      "startTime": "08:00",
                                      "endTime": "09:00",
                                      "notes": "Treino matinal"
                                    }
                                    """.formatted(studentId, instructorId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("SCHEDULED"))
                    .andExpect(jsonPath("$.instructorName").value("Instrutor Agenda"))
                    .andReturn();
            String sessionId = JsonPath.read(sessionCreated.getResponse().getContentAsString(), "$.id");

            // Sobreposição de horário para o mesmo aluno retorna 409
            mockMvc.perform(post("/api/admin/sessions")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "sessionDate": "2026-12-16",
                                      "startTime": "08:30",
                                      "endTime": "09:30"
                                    }
                                    """.formatted(studentId)))
                    .andExpect(status().isConflict());

            MvcResult instructorLogin = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.62");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "agenda.inst@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andReturn();
            String instructorToken = JsonPath.read(instructorLogin.getResponse().getContentAsString(), "$.accessToken");

            // Instrutor lê agenda e marca presença (check-in), mas não pode agendar ou excluir sessão
            mockMvc.perform(get("/api/admin/sessions")
                            .param("from", "2026-12-14")
                            .param("to", "2026-12-20")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(sessionId));

            mockMvc.perform(patch("/api/admin/sessions/{sessionId}/attendance", sessionId)
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "status": "COMPLETED",
                                      "notes": "Presença confirmada"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.checkedInAt").isNotEmpty());

            mockMvc.perform(get("/api/admin/sessions/students/{studentId}", studentId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.completedCount").value(1))
                    .andExpect(jsonPath("$.attendanceRatePercent").value(100.0));

            mockMvc.perform(post("/api/admin/sessions")
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete("/api/admin/sessions/{sessionId}", sessionId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", studentId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].action", org.hamcrest.Matchers.hasItems(
                            "SESSION_CREATED",
                            "SESSION_ATTENDANCE_UPDATED"
                    )));

            mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/admin/sessions")
                            .param("from", "2026-12-14")
                            .param("to", "2026-12-20")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(0)));
        } finally {
            userRepository.deleteById(instructorId);
        }
    }

    @Test
    void recurringTrainingSessionsConflictSkipAndSeriesCancelDeleteFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Helena Costa", "11933334444", cleanMedicalHistory()),
                "198.51.100.70",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String adminToken = loginAsAdmin("198.51.100.71");

        MvcResult instructorCreated = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Instrutor Série",
                                  "email": "serie.inst@mkstudio.local",
                                  "password": "Instrutor123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID instructorId = UUID.fromString(JsonPath.read(instructorCreated.getResponse().getContentAsString(), "$.id"));

        try {
            // Sessão existente na quarta da primeira semana gera conflito
            mockMvc.perform(post("/api/admin/sessions")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "sessionDate": "2026-12-16",
                                      "startTime": "08:00",
                                      "endTime": "09:00"
                                    }
                                    """.formatted(studentId)))
                    .andExpect(status().isCreated());

            // Sem skipConflicts -> 409 listando 16/12/2026
            mockMvc.perform(post("/api/admin/sessions/recurring")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "instructorId": "%s",
                                      "startDate": "2026-12-14",
                                      "daysOfWeek": ["MONDAY", "WEDNESDAY", "FRIDAY"],
                                      "weeks": 2,
                                      "startTime": "08:00",
                                      "endTime": "09:00",
                                      "skipConflicts": false,
                                      "notes": "Grade recorrente"
                                    }
                                    """.formatted(studentId, instructorId)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value(containsString("16/12/2026")));

            // Com skipConflicts -> cria 5 sessões e pula 16/12/2026
            MvcResult recurringCreated = mockMvc.perform(post("/api/admin/sessions/recurring")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "instructorId": "%s",
                                      "startDate": "2026-12-14",
                                      "daysOfWeek": ["MONDAY", "WEDNESDAY", "FRIDAY"],
                                      "weeks": 2,
                                      "startTime": "08:00",
                                      "endTime": "09:00",
                                      "skipConflicts": true,
                                      "notes": "Grade recorrente"
                                    }
                                    """.formatted(studentId, instructorId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.createdCount").value(5))
                    .andExpect(jsonPath("$.skippedCount").value(1))
                    .andExpect(jsonPath("$.skippedDates[0]").value("2026-12-16"))
                    .andExpect(jsonPath("$.recurrenceGroupId").isNotEmpty())
                    .andReturn();

            String responseJson = recurringCreated.getResponse().getContentAsString();
            String secondSessionId = JsonPath.read(responseJson, "$.sessions[1].id");

            // RBAC: INSTRUCTOR recebe 403 nos endpoints de recorrência/série
            MvcResult instructorLogin = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.72");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "serie.inst@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andReturn();
            String instructorToken = JsonPath.read(instructorLogin.getResponse().getContentAsString(), "$.accessToken");

            mockMvc.perform(post("/api/admin/sessions/recurring")
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/admin/sessions/{sessionId}/cancel-future", secondSessionId)
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(delete("/api/admin/sessions/{sessionId}", secondSessionId)
                            .param("scope", "FUTURE")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            // Cancelamento da série a partir da 2ª ocorrência (cancela 4 sessões futuras, mantém 1ª)
            mockMvc.perform(post("/api/admin/sessions/{sessionId}/cancel-future", secondSessionId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.canceledCount").value(4));

            // Exclusão da série a partir da 2ª ocorrência (remove 4, mantém 1ª da série + 1 avulsa)
            mockMvc.perform(delete("/api/admin/sessions/{sessionId}", secondSessionId)
                            .param("scope", "FUTURE")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/admin/sessions")
                            .param("from", "2026-12-14")
                            .param("to", "2026-12-27")
                            .param("studentId", studentId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)));

            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", studentId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].action", org.hamcrest.Matchers.hasItems(
                            "SESSION_CREATED",
                            "SESSION_ATTENDANCE_UPDATED",
                            "SESSION_DELETED"
                    )));

            mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        } finally {
            userRepository.deleteById(instructorId);
        }
    }

    @Test
    void billingPaymentsRbacAuditAndCascadeDeleteFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Patrícia Rocha", "11911112222", cleanMedicalHistory()),
                "198.51.100.80",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String adminToken = loginAsAdmin("198.51.100.81");

        MvcResult instructorCreated = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Instrutor Sem Financeiro",
                                  "email": "sem.financeiro@mkstudio.local",
                                  "password": "Instrutor123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID instructorId = UUID.fromString(JsonPath.read(instructorCreated.getResponse().getContentAsString(), "$.id"));

        try {
            MvcResult createdPayment = mockMvc.perform(post("/api/admin/payments")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "description": "Plano Mensal Dezembro",
                                      "referenceMonth": "2026-12",
                                      "amountCents": 45000,
                                      "dueDate": "2026-12-10"
                                    }
                                    """.formatted(studentId)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.amountCents").value(45000))
                    .andReturn();
            String paymentId = JsonPath.read(createdPayment.getResponse().getContentAsString(), "$.id");

            MvcResult instructorLogin = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.82");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "sem.financeiro@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andReturn();
            String instructorToken = JsonPath.read(instructorLogin.getResponse().getContentAsString(), "$.accessToken");

            mockMvc.perform(get("/api/admin/payments")
                            .header("Authorization", "Bearer " + instructorToken))
                    .andExpect(status().isForbidden());

            mockMvc.perform(patch("/api/admin/payments/{paymentId}/pay", paymentId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"paymentMethod\":\"PIX\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("PAID"))
                    .andExpect(jsonPath("$.paymentMethod").value("PIX"))
                    .andExpect(jsonPath("$.paidAt").isNotEmpty());

            mockMvc.perform(get("/api/admin/payments")
                            .param("referenceMonth", "2026-12")
                            .param("studentId", studentId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.receivedAmountCents").value(45000))
                    .andExpect(jsonPath("$.paidCount").value(1));

            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", studentId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].action", org.hamcrest.Matchers.hasItems(
                            "PAYMENT_CREATED",
                            "PAYMENT_MARKED_PAID"
                    )));

            mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/admin/payments")
                            .param("referenceMonth", "2026-12")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.payments", hasSize(0)));
        } finally {
            userRepository.deleteById(instructorId);
        }
    }

    @Test
    void studentBillingPlanAndIdempotentMonthlyBatchGenerationFlow() throws Exception {
        PublicRegistrationResponse registeredWithPlan = studentService.register(
                registrationRequest("Fernanda Alves", "11912345678", cleanMedicalHistory()),
                "198.51.100.85",
                "IntegrationTest"
        );
        PublicRegistrationResponse registeredNoPlan = studentService.register(
                registrationRequest("Diego Martins", "11987650000", cleanMedicalHistory()),
                "198.51.100.85",
                "IntegrationTest"
        );
        UUID studentWithPlanId = registeredWithPlan.studentId();
        UUID studentNoPlanId = registeredNoPlan.studentId();
        studentService.updateStatus(studentWithPlanId, StudentStatus.ACTIVE);
        studentService.updateStatus(studentNoPlanId, StudentStatus.ACTIVE);

        String adminToken = loginAsAdmin("198.51.100.86");

        MvcResult instructorCreated = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Instrutor Sem Plano",
                                  "email": "sem.plano@mkstudio.local",
                                  "password": "Instrutor123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID instructorId = UUID.fromString(JsonPath.read(instructorCreated.getResponse().getContentAsString(), "$.id"));

        try {
            // Configurar plano mensal para Fernanda Alves
            mockMvc.perform(patch("/api/admin/students/{id}/billing-plan", studentWithPlanId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "planName": "Plano Hipertrofia 3x",
                                      "monthlyFeeCents": 42000,
                                      "billingDueDay": 10
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.planName").value("Plano Hipertrofia 3x"))
                    .andExpect(jsonPath("$.monthlyFeeCents").value(42000))
                    .andExpect(jsonPath("$.billingDueDay").value(10));

            // RBAC: INSTRUCTOR recebe 403
            MvcResult instructorLogin = mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.87");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "email": "sem.plano@mkstudio.local",
                                      "password": "Instrutor123"
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andReturn();
            String instructorToken = JsonPath.read(instructorLogin.getResponse().getContentAsString(), "$.accessToken");

            mockMvc.perform(patch("/api/admin/students/{id}/billing-plan", studentWithPlanId)
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/admin/payments/generate-monthly")
                            .header("Authorization", "Bearer " + instructorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"referenceMonth\":\"2027-02\",\"dryRun\":true}"))
                    .andExpect(status().isForbidden());

            // Preview dryRun=true não persiste cobranças
            mockMvc.perform(post("/api/admin/payments/generate-monthly")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"referenceMonth\":\"2027-02\",\"dryRun\":true}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dryRun").value(true))
                    .andExpect(jsonPath("$.eligibleCount").value(1))
                    .andExpect(jsonPath("$.generatedCount").value(0))
                    .andExpect(jsonPath("$.missingPlanCount").value(1))
                    .andExpect(jsonPath("$.totalAmountCents").value(42000))
                    .andExpect(jsonPath("$.candidates[0].dueDate").value("2027-02-10"));

            mockMvc.perform(get("/api/admin/payments")
                            .param("referenceMonth", "2027-02")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.payments", hasSize(0)));

            // Execução real dryRun=false gera 1 cobrança PENDING e grava audit_log
            mockMvc.perform(post("/api/admin/payments/generate-monthly")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"referenceMonth\":\"2027-02\",\"dryRun\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dryRun").value(false))
                    .andExpect(jsonPath("$.generatedCount").value(1))
                    .andExpect(jsonPath("$.generatedPayments[0].status").value("PENDING"))
                    .andExpect(jsonPath("$.generatedPayments[0].amountCents").value(42000));

            // Idempotência: segunda execução não duplica
            mockMvc.perform(post("/api/admin/payments/generate-monthly")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"referenceMonth\":\"2027-02\",\"dryRun\":false}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.eligibleCount").value(0))
                    .andExpect(jsonPath("$.generatedCount").value(0))
                    .andExpect(jsonPath("$.alreadyBilledCount").value(1));

            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", studentWithPlanId.toString())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].action", org.hamcrest.Matchers.hasItems(
                            "STUDENT_UPDATED",
                            "PAYMENT_CREATED"
                    )));

            mockMvc.perform(delete("/api/admin/students/{id}", studentWithPlanId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
            mockMvc.perform(delete("/api/admin/students/{id}", studentNoPlanId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        } finally {
            userRepository.deleteById(instructorId);
        }
    }

    @Test
    void httpOnlyCookieRefreshRotationReuseDetectionAndCsrfFlow() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.90");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mkstudio.local\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andReturn();

        List<String> loginCookies = loginResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String access1 = extractCookieValueFromSetCookie(loginCookies, AuthCookieService.ACCESS_TOKEN_COOKIE);
        String refresh1 = extractCookieValueFromSetCookie(loginCookies, AuthCookieService.REFRESH_TOKEN_COOKIE);
        String csrf1 = extractCookieValueFromSetCookie(loginCookies, AuthCookieService.CSRF_TOKEN_COOKIE);

        assertThat(access1).isNotBlank();
        assertThat(refresh1).isNotBlank();
        assertThat(csrf1).isNotBlank();

        // /api/auth/me e rotas /api/admin funcionam apenas com o cookie HttpOnly (sem header Authorization)
        mockMvc.perform(get("/api/auth/me")
                        .cookie(new Cookie(AuthCookieService.ACCESS_TOKEN_COOKIE, access1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@mkstudio.local"))
                .andExpect(jsonPath("$.role").value("ADMIN"));

        mockMvc.perform(get("/api/admin/students/summary")
                        .cookie(new Cookie(AuthCookieService.ACCESS_TOKEN_COOKIE, access1)))
                .andExpect(status().isOk());

        // Requisição mutante com cookie sem header X-XSRF-TOKEN falha com 403 CSRF
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh1),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf1)
                        ))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("CSRF")));

        // Refresh com CSRF válido emite novo par de cookies rotacionado
        MvcResult refreshResult = mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.90");
                            return req;
                        })
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh1),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf1)
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf1))
                .andExpect(status().isOk())
                .andReturn();

        List<String> refreshedCookies = refreshResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String refresh2 = extractCookieValueFromSetCookie(refreshedCookies, AuthCookieService.REFRESH_TOKEN_COOKIE);
        String csrf2 = extractCookieValueFromSetCookie(refreshedCookies, AuthCookieService.CSRF_TOKEN_COOKIE);
        assertThat(refresh2).isNotBlank().isNotEqualTo(refresh1);
        assertThat(csrf2).isNotBlank();

        // Reutilização do refresh1 já revogado retorna 401 e revoga toda a família (incluindo refresh2!)
        mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.90");
                            return req;
                        })
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh1),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf2)
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf2))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.90");
                            return req;
                        })
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh2),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf2)
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf2))
                .andExpect(status().isUnauthorized());

        // Novo login seguido de logout limpa cookies e revoga refresh token no banco
        MvcResult secondLogin = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.91");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mkstudio.local\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        List<String> secondCookies = secondLogin.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
        String refresh3 = extractCookieValueFromSetCookie(secondCookies, AuthCookieService.REFRESH_TOKEN_COOKIE);
        String csrf3 = extractCookieValueFromSetCookie(secondCookies, AuthCookieService.CSRF_TOKEN_COOKIE);

        MvcResult logoutResult = mockMvc.perform(post("/api/auth/logout")
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh3),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf3)
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf3))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(logoutResult.getResponse().getHeaders(HttpHeaders.SET_COOKIE))
                .anySatisfy(h -> assertThat(h).contains("mk_access_token=").contains("Max-Age=0"))
                .anySatisfy(h -> assertThat(h).contains("mk_refresh_token=").contains("Max-Age=0"))
                .anySatisfy(h -> assertThat(h).contains("mk_csrf_token=").contains("Max-Age=0"));

        mockMvc.perform(post("/api/auth/refresh")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.91");
                            return req;
                        })
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, refresh3),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, csrf3)
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf3))
                .andExpect(status().isUnauthorized());
    }

    private static String extractCookieValueFromSetCookie(List<String> headers, String cookieName) {
        String prefix = cookieName + "=";
        return headers.stream()
                .filter(h -> h.startsWith(prefix))
                .findFirst()
                .map(h -> {
                    int end = h.indexOf(';');
                    String raw = end >= 0 ? h.substring(prefix.length(), end) : h.substring(prefix.length());
                    return raw.trim();
                })
                .orElse("");
    }

    @Test
    void workoutPlansCrudDuplicateLoadProgressionAndCascadeDeleteFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Renata Treino", "11944445555", cleanMedicalHistory()),
                "198.51.100.90",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String token = loginAsAdmin("198.51.100.91");

        // Create Treino A
        MvcResult createResult = mockMvc.perform(post("/api/admin/students/{id}/workouts", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "divisionLabel": "A",
                                  "title": "Inferiores",
                                  "goalNotes": "Foco em quadríceps",
                                  "exercises": [
                                    {
                                      "name": "Agachamento livre",
                                      "muscleGroup": "Quadríceps",
                                      "setsCount": 4,
                                      "repsTarget": "8-10",
                                      "targetLoadKg": 40.0,
                                      "restSeconds": 90
                                    }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.divisionLabel").value("A"))
                .andExpect(jsonPath("$.exercises", hasSize(1)))
                .andReturn();

        String planId = JsonPath.read(createResult.getResponse().getContentAsString(), "$.id");
        String exerciseId = JsonPath.read(createResult.getResponse().getContentAsString(), "$.exercises[0].id");

        // Duplicate to Treino B (no logs copied)
        mockMvc.perform(post("/api/admin/students/{id}/workouts/{planId}/duplicate", studentId, planId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.divisionLabel").value("B"))
                .andExpect(jsonPath("$.exercises[0].logsCount").value(0));

        // Log two progressive loads: 40.0 -> 45.0
        mockMvc.perform(post("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs",
                        studentId, planId, exerciseId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "performedDate": "2026-12-10",
                                  "setsCompleted": 4,
                                  "repsPerformed": "10",
                                  "loadKg": 40.0
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs",
                        studentId, planId, exerciseId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "performedDate": "2026-12-17",
                                  "setsCompleted": 4,
                                  "repsPerformed": "9",
                                  "loadKg": 45.0,
                                  "notes": "Boa execução"
                                }
                                """))
                .andExpect(status().isCreated());

        // Edit Treino A preserving exercise ID and load history
        mockMvc.perform(put("/api/admin/students/{id}/workouts/{planId}", studentId, planId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "divisionLabel": "A",
                                  "title": "Inferiores — Fase 2",
                                  "exercises": [
                                    {
                                      "id": "%s",
                                      "name": "Agachamento livre com barra",
                                      "muscleGroup": "Quadríceps",
                                      "setsCount": 4,
                                      "repsTarget": "8-10",
                                      "targetLoadKg": 45.0,
                                      "restSeconds": 120
                                    }
                                  ]
                                }
                                """.formatted(exerciseId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Inferiores — Fase 2"))
                .andExpect(jsonPath("$.exercises[0].id").value(exerciseId))
                .andExpect(jsonPath("$.exercises[0].latestLoadKg").value(45.0))
                .andExpect(jsonPath("$.exercises[0].previousLoadKg").value(40.0))
                .andExpect(jsonPath("$.exercises[0].loadDeltaKg").value(5.0))
                .andExpect(jsonPath("$.exercises[0].logsCount").value(2));

        // Verify audit logs recorded
        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .param("action", "WORKOUT_LOAD_LOGGED")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        // Cascade delete when student is deleted
        studentRepository.deleteById(studentId);
        Integer remainingPlans = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM workout_plans WHERE student_id = ?",
                Integer.class,
                studentId
        );
        Integer remainingLogs = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM workout_exercise_logs WHERE student_id = ?",
                Integer.class,
                studentId
        );
        assertThat(remainingPlans).isZero();
        assertThat(remainingLogs).isZero();
    }

    @Test
    void perimetryAndEvolutionPhotosLgpdFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Camila Perimetria", "11933332222", cleanMedicalHistory()),
                "198.51.100.95",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        String token = loginAsAdmin("198.51.100.96");

        // Reassessment with perimetry only (valid!)
        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "perimetry": {
                                    "chestCm": 92.5,
                                    "waistCm": 70.0,
                                    "hipCm": 98.0
                                  }
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.latestAnamnesis.physicalAssessment.perimetry.waistCm").value(70.0))
                .andExpect(jsonPath("$.latestAnamnesis.physicalAssessment.perimetry.hipCm").value(98.0));

        // JSON export includes perimetry
        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.anamneses[0].physicalAssessment.perimetry.chestCm").value(92.5));

        // Upload valid PNG evolution photo
        byte[] validPng = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        MockMultipartFile file = new MockMultipartFile("file", "frente.png", "image/png", validPng);
        MvcResult uploadResult = mockMvc.perform(multipart("/api/admin/students/{id}/evolution-photos", studentId)
                        .file(file)
                        .param("takenDate", "2026-12-23")
                        .param("angle", "FRONT")
                        .param("notes", "Foto inicial")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png"))
                .andExpect(jsonPath("$.signedUrl").isNotEmpty())
                .andReturn();

        String photoId = JsonPath.read(uploadResult.getResponse().getContentAsString(), "$.id");
        String signedUrl = JsonPath.read(uploadResult.getResponse().getContentAsString(), "$.signedUrl");
        String storageKey = jdbcTemplate.queryForObject(
                "SELECT storage_key FROM student_evolution_photos WHERE id = ?",
                String.class,
                UUID.fromString(photoId)
        );

        // Fetch via signed URL -> 200 with private no-store cache headers
        mockMvc.perform(get("/api" + signedUrl)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        // Invalid signature -> 403
        mockMvc.perform(get("/api/admin/students/{id}/evolution-photos/{photoId}/content", studentId, photoId)
                        .param("expires", "9999999999")
                        .param("sig", "tampered")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());

        // Audit logs recorded for upload and view
        mockMvc.perform(get("/api/admin/audit-logs")
                        .param("studentId", studentId.toString())
                        .param("action", "EVOLUTION_PHOTO_VIEWED")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // LGPD retention purge removes both DB row and physical file
        studentService.updateStatus(studentId, StudentStatus.INACTIVE);
        jdbcTemplate.update(
                "UPDATE students SET inactivated_at = NOW() - INTERVAL '800 days' WHERE id = ?",
                studentId
        );
        mockMvc.perform(post("/api/admin/retention/execute")
                        .param("dryRun", "false")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purgedCount").value(1));

        Integer remainingPhotos = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM student_evolution_photos WHERE student_id = ?",
                Integer.class,
                studentId
        );
        assertThat(remainingPhotos).isZero();
        java.nio.file.Path photoFile = java.nio.file.Path.of(
                System.getProperty("java.io.tmpdir"),
                "mk-studio-private-photos",
                storageKey
        );
        assertThat(java.nio.file.Files.exists(photoFile)).isFalse();
    }

    @Test
    void reassessmentsDueAlertThresholdAndResolutionFlow() throws Exception {
        PublicRegistrationResponse registered = studentService.register(
                registrationRequest("Beatriz Reavaliar", "11922223333", cleanMedicalHistory()),
                "198.51.100.98",
                "IntegrationTest"
        );
        UUID studentId = registered.studentId();
        studentService.updateStatus(studentId, StudentStatus.ACTIVE);

        String token = loginAsAdmin("198.51.100.99");

        // Initially not due (fresh assessment)
        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .param("days", "60")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s')]".formatted(studentId)).isEmpty());

        // Backdate anamnesis to 75 days ago -> due at 60d, not at 90d
        jdbcTemplate.update(
                "UPDATE student_anamneses SET created_at = NOW() - INTERVAL '75 days' WHERE student_id = ?",
                studentId
        );
        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .param("days", "60")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s' && @.overdue90Days == false)]".formatted(studentId), hasSize(1)));

        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .param("days", "90")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s')]".formatted(studentId)).isEmpty());

        // Backdate to 95 days ago -> due at 90d with overdue90Days=true
        jdbcTemplate.update(
                "UPDATE student_anamneses SET created_at = NOW() - INTERVAL '95 days' WHERE student_id = ?",
                studentId
        );
        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .param("days", "90")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s' && @.overdue90Days == true)]".formatted(studentId), hasSize(1)));

        // Creating a reassessment clears the alert immediately
        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\": 62.5}"))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .param("days", "60")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s')]".formatted(studentId)).isEmpty());
    }

    @Test
    void studentPortalOtpMagicLinkRefreshIsolationAndAuditFlow() throws Exception {
        PublicRegistrationResponse regA = studentService.register(
                registrationRequest("Aluna Alfa", "11977770001", cleanMedicalHistory()),
                "198.51.100.120",
                "IntegrationTest"
        );
        PublicRegistrationResponse regB = studentService.register(
                registrationRequest("Aluno Beta", "11977770002", cleanMedicalHistory()),
                "198.51.100.121",
                "IntegrationTest"
        );
        PublicRegistrationResponse regInactive = studentService.register(
                registrationRequest("Aluna Inativa", "11977770003", cleanMedicalHistory()),
                "198.51.100.122",
                "IntegrationTest"
        );

        studentService.updateStatus(regA.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(regB.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(regInactive.studentId(), StudentStatus.INACTIVE);

        Student studentA = studentRepository.findById(regA.studentId()).orElseThrow();
        studentA.setEmail("alfa@exemplo.com");
        studentRepository.save(studentA);

        // Inactive student request returns neutral 200 and creates no challenge
        mockMvc.perform(post("/api/student/auth/request-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.130");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11977770003\"}"))
                .andExpect(status().isOk());
        assertThat(studentAuthChallengeRepository
                .findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(regInactive.studentId()))
                .isEmpty();

        // Active student OTP request creates challenge and audit log
        mockMvc.perform(post("/api/student/auth/request-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.131");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"(11) 97777-0001\",\"channel\":\"WHATSAPP\"}"))
                .andExpect(status().isOk());

        StudentAuthChallenge challenge = studentAuthChallengeRepository
                .findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(regA.studentId())
                .orElseThrow();
        assertThat(auditLogRepository.findAll())
                .anyMatch(a -> a.getAction().name().equals("STUDENT_PORTAL_OTP_REQUESTED")
                        && regA.studentId().equals(a.getStudentId()));

        // Seed known OTP and magic token on the persisted challenge
        String knownOtp = "482913";
        String knownMagic = "integration-magic-token-alfa-001";
        challenge.setOtpHash(StudentPortalAuthService.sha256Hex(challenge.getId() + ":" + knownOtp));
        challenge.setMagicTokenHash(StudentPortalAuthService.sha256Hex(knownMagic));
        studentAuthChallengeRepository.save(challenge);

        // Wrong OTP fails with 401 and records failure audit log
        mockMvc.perform(post("/api/student/auth/verify-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.132");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11977770001\",\"code\":\"000000\"}"))
                .andExpect(status().isUnauthorized());

        assertThat(auditLogRepository.findAll())
                .anyMatch(a -> a.getAction().name().equals("STUDENT_PORTAL_LOGIN_FAILED")
                        && regA.studentId().equals(a.getStudentId()));

        // Correct OTP succeeds, issues isolated student cookies, and audits login
        MvcResult otpResult = mockMvc.perform(post("/api/student/auth/verify-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.133");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11977770001\",\"code\":\"" + knownOtp + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.student.studentId").value(regA.studentId().toString()))
                .andExpect(jsonPath("$.student.role").value("STUDENT"))
                .andReturn();

        Cookie studentAccess = otpResult.getResponse().getCookie(AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE);
        Cookie studentRefresh = otpResult.getResponse().getCookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE);
        Cookie csrf = otpResult.getResponse().getCookie(AuthCookieService.CSRF_TOKEN_COOKIE);
        assertThat(studentAccess).isNotNull();
        assertThat(studentRefresh).isNotNull();
        assertThat(csrf).isNotNull();

        assertThat(auditLogRepository.findAll())
                .anyMatch(a -> a.getAction().name().equals("STUDENT_PORTAL_LOGIN_SUCCEEDED")
                        && regA.studentId().equals(a.getStudentId()));

        // GET /api/student/me returns only Student A
        mockMvc.perform(get("/api/student/me").cookie(studentAccess))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(regA.studentId().toString()))
                .andExpect(jsonPath("$.fullName").value("Aluna Alfa"));

        // Role isolation: student token blocked from admin & staff routes; admin token blocked from student portal
        String studentBearer = JsonPath.read(otpResult.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/api/admin/students")
                        .header("Authorization", "Bearer " + studentBearer))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + studentBearer))
                .andExpect(status().isForbidden());

        String adminBearer = loginAsAdmin("198.51.100.134");
        mockMvc.perform(get("/api/student/me")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isForbidden());

        // Refresh rotates token; reusing old token revokes entire family
        MvcResult refreshResult = mockMvc.perform(post("/api/student/auth/refresh")
                        .cookie(studentRefresh, csrf)
                        .header(AuthCookieService.CSRF_HEADER_NAME, csrf.getValue()))
                .andExpect(status().isOk())
                .andReturn();
        Cookie rotatedRefresh = refreshResult.getResponse().getCookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE);
        Cookie rotatedCsrf = refreshResult.getResponse().getCookie(AuthCookieService.CSRF_TOKEN_COOKIE);
        assertThat(rotatedRefresh).isNotNull();
        assertThat(rotatedRefresh.getValue()).isNotEqualTo(studentRefresh.getValue());

        mockMvc.perform(post("/api/student/auth/refresh")
                        .cookie(studentRefresh, rotatedCsrf)
                        .header(AuthCookieService.CSRF_HEADER_NAME, rotatedCsrf.getValue()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/student/auth/refresh")
                        .cookie(rotatedRefresh, rotatedCsrf)
                        .header(AuthCookieService.CSRF_HEADER_NAME, rotatedCsrf.getValue()))
                .andExpect(status().isUnauthorized());

        // Magic link login works once and rejects replay
        StudentAuthChallenge magicChallenge = new StudentAuthChallenge();
        magicChallenge.setId(UUID.randomUUID());
        magicChallenge.setStudent(studentA);
        magicChallenge.setChannel(StudentAuthChannel.EMAIL);
        magicChallenge.setOtpHash(StudentPortalAuthService.sha256Hex("unused"));
        magicChallenge.setMagicTokenHash(StudentPortalAuthService.sha256Hex("integration-magic-token-alfa-002"));
        magicChallenge.setExpiresAt(Instant.now().plusSeconds(300));
        studentAuthChallengeRepository.save(magicChallenge);

        MvcResult magicResult = mockMvc.perform(post("/api/student/auth/verify-magic-link")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.135");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"integration-magic-token-alfa-002\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.student.studentId").value(regA.studentId().toString()))
                .andReturn();

        mockMvc.perform(post("/api/student/auth/verify-magic-link")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.136");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"integration-magic-token-alfa-002\"}"))
                .andExpect(status().isUnauthorized());

        // Logout clears cookies and records audit log
        Cookie magicRefresh = magicResult.getResponse().getCookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE);
        Cookie magicCsrf = magicResult.getResponse().getCookie(AuthCookieService.CSRF_TOKEN_COOKIE);
        mockMvc.perform(post("/api/student/auth/logout")
                        .cookie(magicRefresh, magicCsrf)
                        .header(AuthCookieService.CSRF_HEADER_NAME, magicCsrf.getValue()))
                .andExpect(status().isOk());

        assertThat(auditLogRepository.findAll())
                .anyMatch(a -> a.getAction().name().equals("STUDENT_PORTAL_LOGOUT")
                        && regA.studentId().equals(a.getStudentId()));
        assertThat(studentRefreshTokenRepository.findByTokenHash(
                StudentPortalAuthService.sha256Hex(magicRefresh.getValue())
        )).get().extracting("revokedAt").isNotNull();
    }

    @Test
    void studentPortalFullRoutineAndCrossStudentIsolation() throws Exception {
        PublicRegistrationResponse regA = studentService.register(
                registrationRequest("Aluna Rotina A", "11966660001", cleanMedicalHistory()),
                "198.51.100.140",
                "IntegrationTest"
        );
        PublicRegistrationResponse regB = studentService.register(
                registrationRequest("Aluno Rotina B", "11966660002", cleanMedicalHistory()),
                "198.51.100.141",
                "IntegrationTest"
        );
        studentService.updateStatus(regA.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(regB.studentId(), StudentStatus.ACTIVE);

        String adminBearer = loginAsAdmin("198.51.100.142");

        // Create workout plans for A and B
        MvcResult planARes = mockMvc.perform(post("/api/admin/students/{id}/workouts", regA.studentId())
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "divisionLabel": "A",
                                  "title": "Inferiores",
                                  "active": true,
                                  "exercises": [
                                    { "name": "Agachamento", "muscleGroup": "Quadríceps", "setsCount": 4, "repsTarget": "8-10" },
                                    { "name": "Leg Press", "muscleGroup": "Pernas", "setsCount": 3, "repsTarget": "12" }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String planAId = JsonPath.read(planARes.getResponse().getContentAsString(), "$.id");
        String exA1Id = JsonPath.read(planARes.getResponse().getContentAsString(), "$.exercises[0].id");

        MvcResult planBRes = mockMvc.perform(post("/api/admin/students/{id}/workouts", regB.studentId())
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "divisionLabel": "A",
                                  "title": "Superiores",
                                  "active": true,
                                  "exercises": [
                                    { "name": "Supino", "muscleGroup": "Peito", "setsCount": 4, "repsTarget": "10" }
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String planBId = JsonPath.read(planBRes.getResponse().getContentAsString(), "$.id");

        // Create sessions: A future (>48h), A near (<2h), B future
        LocalDate futureDate = LocalDate.now().plusDays(3);
        MvcResult sessionAFutureRes = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "10:00",
                                  "endTime": "11:00"
                                }
                                """.formatted(regA.studentId(), futureDate)))
                .andExpect(status().isCreated())
                .andReturn();
        String sessionAFutureId = JsonPath.read(sessionAFutureRes.getResponse().getContentAsString(), "$.id");

        MvcResult sessionBFutureRes = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "12:00",
                                  "endTime": "13:00"
                                }
                                """.formatted(regB.studentId(), futureDate)))
                .andExpect(status().isCreated())
                .andReturn();
        String sessionBFutureId = JsonPath.read(sessionBFutureRes.getResponse().getContentAsString(), "$.id");

        // Create a reassessment with perimetry for A
        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", regA.studentId())
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "weightKg": 63.0,
                                  "heightCm": 168.0,
                                  "perimetry": { "waistCm": 71.5, "hipCm": 98.0 }
                                }
                                """))
                .andExpect(status().isCreated());

        // Create pending & paid payments for A
        mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade 12/2026",
                                  "referenceMonth": "2026-12",
                                  "amountCents": 45000,
                                  "dueDate": "%s"
                                }
                                """.formatted(regA.studentId(), LocalDate.now().plusDays(5))))
                .andExpect(status().isCreated());

        MvcResult paidPaymentRes = mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade 11/2026",
                                  "referenceMonth": "2026-11",
                                  "amountCents": 45000,
                                  "dueDate": "%s"
                                }
                                """.formatted(regA.studentId(), LocalDate.now().minusDays(25))))
                .andExpect(status().isCreated())
                .andReturn();
        String paidPaymentId = JsonPath.read(paidPaymentRes.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(patch("/api/admin/payments/{id}/pay", paidPaymentId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\"}"))
                .andExpect(status().isOk());

        // Login as Student A via OTP
        Student studentA = studentRepository.findById(regA.studentId()).orElseThrow();
        StudentAuthChallenge challenge = new StudentAuthChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setStudent(studentA);
        challenge.setChannel(StudentAuthChannel.WHATSAPP);
        challenge.setOtpHash(StudentPortalAuthService.sha256Hex(challenge.getId() + ":771122"));
        challenge.setMagicTokenHash(StudentPortalAuthService.sha256Hex("magic-rotina-a"));
        challenge.setExpiresAt(Instant.now().plusSeconds(300));
        studentAuthChallengeRepository.save(challenge);

        MvcResult loginRes = mockMvc.perform(post("/api/student/auth/verify-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.143");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11966660001\",\"code\":\"771122\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String studentABearer = JsonPath.read(loginRes.getResponse().getContentAsString(), "$.accessToken");

        // Workouts: A sees only own plan, completes it, and gets 404 on B's plan
        mockMvc.perform(get("/api/student/workouts").header("Authorization", "Bearer " + studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.plans", hasSize(1)))
                .andExpect(jsonPath("$.plans[0].title").value("Inferiores"));

        mockMvc.perform(post("/api/student/workouts/{planId}/completions", planAId)
                        .header("Authorization", "Bearer " + studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"completedExerciseIds\":[\"%s\"],\"notes\":\"Treino ótimo\"}".formatted(exA1Id)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.completedExercisesCount").value(1))
                .andExpect(jsonPath("$.totalExercisesCount").value(2));

        mockMvc.perform(post("/api/student/workouts/{planId}/completions", planBId)
                        .header("Authorization", "Bearer " + studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        // Sessions: A sees own session, requests reschedule, and gets 404 on B's session
        mockMvc.perform(get("/api/student/sessions").header("Authorization", "Bearer " + studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upcomingSessions", hasSize(1)))
                .andExpect(jsonPath("$.upcomingSessions[0].canRequestChange").value(true));

        mockMvc.perform(post("/api/student/sessions/{id}/request", sessionAFutureId)
                        .header("Authorization", "Bearer " + studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "requestType": "RESCHEDULE",
                                  "reason": "Viagem a trabalho",
                                  "preferredDate": "%s",
                                  "preferredTime": "18:00"
                                }
                                """.formatted(futureDate.plusDays(1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));

        mockMvc.perform(post("/api/student/sessions/{id}/request", sessionBFutureId)
                        .header("Authorization", "Bearer " + studentABearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestType\":\"ABSENCE_NOTICE\",\"reason\":\"Teste\"}"))
                .andExpect(status().isNotFound());

        // Evolution: 2 assessments with weight/BMI/perimetry
        mockMvc.perform(get("/api/student/evolution").header("Authorization", "Bearer " + studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assessments", hasSize(2)))
                .andExpect(jsonPath("$.assessments[0].perimetry.waistCm").value(71.5))
                .andExpect(jsonPath("$.assessments[0].bmi").value(22.3));

        // Billing: pending has BR Code Pix, paid has receiptCode
        mockMvc.perform(get("/api/student/billing").header("Authorization", "Bearer " + studentABearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(1))
                .andExpect(jsonPath("$.paidCount").value(1))
                .andExpect(jsonPath("$.payments[?(@.status == 'PENDING')].pixPayload").value(
                        org.hamcrest.Matchers.hasItem(containsString("br.gov.bcb.pix"))))
                .andExpect(jsonPath("$.payments[?(@.status == 'PAID')].receiptCode").value(
                        org.hamcrest.Matchers.hasItem(containsString("MK-"))));
    }

    @Test
    void studioPixSettingsAndQrCodeGenerationFlow() throws Exception {
        PublicRegistrationResponse reg = studentService.register(
                registrationRequest("Aluno Pix Chave", "11955550001", cleanMedicalHistory()),
                "198.51.100.150",
                "IntegrationTest"
        );
        studentService.updateStatus(reg.studentId(), StudentStatus.ACTIVE);
        String adminBearer = loginAsAdmin("198.51.100.151");

        // Admin configures the studio's own Pix key
        mockMvc.perform(put("/api/admin/payments/pix-settings")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "pixKey": "financeiro@mkstudio.com.br",
                                  "pixKeyType": "EMAIL",
                                  "recipientName": "MK STUDIO PERSONAL",
                                  "city": "PIRACAIA",
                                  "instructions": "Envie o comprovante pelo WhatsApp."
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pixKey").value("financeiro@mkstudio.com.br"));

        // Creating a payment automatically generates EMVCo copy-paste + SVG QR Code using that key
        mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade Pix Chave",
                                  "referenceMonth": "2026-12",
                                  "amountCents": 39900,
                                  "dueDate": "%s"
                                }
                                """.formatted(reg.studentId(), LocalDate.now().plusDays(7))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pixCopyPaste").value(containsString("br.gov.bcb.pix")))
                .andExpect(jsonPath("$.pixCopyPaste").value(containsString("financeiro@mkstudio.com.br")))
                .andExpect(jsonPath("$.pixQrCodeDataUrl").value(containsString("data:image/svg+xml;base64,")));

        // Student portal reflects the updated studio Pix key and generated QR Code
        Student student = studentRepository.findById(reg.studentId()).orElseThrow();
        StudentAuthChallenge challenge = new StudentAuthChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setStudent(student);
        challenge.setChannel(StudentAuthChannel.WHATSAPP);
        challenge.setOtpHash(StudentPortalAuthService.sha256Hex(challenge.getId() + ":334455"));
        challenge.setMagicTokenHash(StudentPortalAuthService.sha256Hex("magic-pix-chave"));
        challenge.setExpiresAt(Instant.now().plusSeconds(300));
        studentAuthChallengeRepository.save(challenge);

        MvcResult loginRes = mockMvc.perform(post("/api/student/auth/verify-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.152");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11955550001\",\"code\":\"334455\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String studentBearer = JsonPath.read(loginRes.getResponse().getContentAsString(), "$.accessToken");

        mockMvc.perform(get("/api/student/billing")
                        .header("Authorization", "Bearer " + studentBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pixInfo.pixKey").value("financeiro@mkstudio.com.br"))
                .andExpect(jsonPath("$.payments[0].pixPayload").value(containsString("financeiro@mkstudio.com.br")))
                .andExpect(jsonPath("$.payments[0].pixQrCodeDataUrl").value(containsString("data:image/svg+xml;base64,")));
    }

    @Test
    void remindersDispatchOptOutIdempotencyAndChurnRiskFlow() throws Exception {
        PublicRegistrationResponse regOptIn = studentService.register(
                registrationRequest("Aluna OptIn", "11944440001", cleanMedicalHistory()),
                "198.51.100.160",
                "IntegrationTest"
        );
        PublicRegistrationResponse regOptOut = studentService.register(
                registrationRequest("Aluno OptOut", "11944440002", cleanMedicalHistory()),
                "198.51.100.161",
                "IntegrationTest"
        );
        PublicRegistrationResponse regChurn = studentService.register(
                registrationRequest("Aluno Risco Evasao", "11944440003", cleanMedicalHistory()),
                "198.51.100.162",
                "IntegrationTest"
        );
        studentService.updateStatus(regOptIn.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(regOptOut.studentId(), StudentStatus.ACTIVE);
        studentService.updateStatus(regChurn.studentId(), StudentStatus.ACTIVE);

        String adminBearer = loginAsAdmin("198.51.100.163");

        // Opt-out Student B (LGPD)
        mockMvc.perform(patch("/api/admin/students/{id}/communications-opt-in", regOptOut.studentId())
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optIn\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.communicationsOptIn").value(false));

        LocalDate todaySp = LocalDate.now(java.time.ZoneId.of("America/Sao_Paulo"));

        // Create D-1 sessions for OptIn and OptOut
        mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "09:00",
                                  "endTime": "10:00"
                                }
                                """.formatted(regOptIn.studentId(), todaySp.plusDays(1))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "10:00",
                                  "endTime": "11:00"
                                }
                                """.formatted(regOptOut.studentId(), todaySp.plusDays(1))))
                .andExpect(status().isCreated());

        // Create D-2 Pix payment for OptIn
        mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade Lembrete",
                                  "referenceMonth": "2026-12",
                                  "amountCents": 35000,
                                  "dueDate": "%s"
                                }
                                """.formatted(regOptIn.studentId(), todaySp.plusDays(2))))
                .andExpect(status().isCreated());

        // Backdate Churn student creation to 20 days ago (no completed/upcoming sessions)
        jdbcTemplate.update(
                "UPDATE students SET created_at = NOW() - INTERVAL '20 days' WHERE id = ?",
                regChurn.studentId()
        );

        mockMvc.perform(get("/api/admin/reminders/churn-risk")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.studentId == '%s')]".formatted(regChurn.studentId()), hasSize(1)));

        // First run sends reminders & churn alert, skips opt-out
        mockMvc.perform(post("/api/admin/reminders/run")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentCount").value(3))
                .andExpect(jsonPath("$.skippedOptOutCount").value(1))
                .andExpect(jsonPath("$.failedCount").value(0));

        // Second run is strictly idempotent (3 sent + 1 skipped opt-out already recorded)
        mockMvc.perform(post("/api/admin/reminders/run")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentCount").value(0))
                .andExpect(jsonPath("$.skippedDuplicateCount").value(4));

        mockMvc.perform(get("/api/admin/reminders/dispatches")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4));
    }

    @Test
    void sessionPackagesCreditsConsumptionCancellationAndAuditFlow() throws Exception {
        String adminBearer = loginAsAdmin("198.51.100.218");

        PublicRegistrationResponse pkgStudent = studentService.register(
                registrationRequest("Beatriz Pacote", "11955551181", cleanMedicalHistory()),
                "198.51.100.219",
                "IntegrationTest"
        );
        PublicRegistrationResponse monthlyStudent = studentService.register(
                registrationRequest("Diego Mensalista", "11955551182", cleanMedicalHistory()),
                "198.51.100.220",
                "IntegrationTest"
        );

        UUID pkgStudentId = pkgStudent.studentId();
        UUID monthlyStudentId = monthlyStudent.studentId();
        LocalDate futureDate = LocalDate.now(ZoneId.of("America/Sao_Paulo")).plusDays(3);
        LocalDate todaySp = LocalDate.now(ZoneId.of("America/Sao_Paulo"));

        // Create package of 2 credits
        MvcResult pkgResult = mockMvc.perform(post("/api/admin/students/{id}/packages", pkgStudentId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Pacote 2 aulas",
                                  "totalCredits": 2,
                                  "priceCents": 30000,
                                  "expiresAt": "%s"
                                }
                                """.formatted(futureDate.plusMonths(1))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.remainingCredits").value(2))
                .andReturn();
        String packageId = JsonPath.read(pkgResult.getResponse().getContentAsString(), "$.id");

        // Create session for package student and complete -> consumes 1 credit
        MvcResult s1Result = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "09:00",
                                  "endTime": "10:00"
                                }
                                """.formatted(pkgStudentId, futureDate)))
                .andExpect(status().isCreated())
                .andReturn();
        String s1Id = JsonPath.read(s1Result.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", s1Id)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/students/{id}/credits", pkgStudentId)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packageCreditsRemaining").value(1))
                .andExpect(jsonPath("$.totalAvailableCredits").value(1));

        // Revert COMPLETED -> SCHEDULED -> refunds 1 credit back to package
        mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", s1Id)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SCHEDULED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/students/{id}/credits", pkgStudentId)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packageCreditsRemaining").value(2));

        // Cancel package -> zeros remaining credits
        mockMvc.perform(patch("/api/admin/students/{id}/packages/{pkgId}/cancel", pkgStudentId, packageId)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.remainingCredits").value(0));

        // Monthly student: cancel early session (3 days ahead) -> grants 1 makeup credit
        MvcResult earlySession = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "10:00",
                                  "endTime": "11:00"
                                }
                                """.formatted(monthlyStudentId, futureDate)))
                .andExpect(status().isCreated())
                .andReturn();
        String earlySessionId = JsonPath.read(earlySession.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", earlySessionId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELED\"}"))
                .andExpect(status().isOk());

        // Monthly student: cancel late session (today 00:01) -> no additional makeup credit
        MvcResult lateSession = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "00:01",
                                  "endTime": "01:00"
                                }
                                """.formatted(monthlyStudentId, todaySp)))
                .andExpect(status().isCreated())
                .andReturn();
        String lateSessionId = JsonPath.read(lateSession.getResponse().getContentAsString(), "$.id");

        mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", lateSessionId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELED\"}"))
                .andExpect(status().isOk());

        // Manual adjustment +1 makeup credit -> total 2
        mockMvc.perform(post("/api/admin/students/{id}/credits/adjust", monthlyStudentId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delta\":1,\"reason\":\"Cortesia integração\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.makeupCreditsRemaining").value(2));

        // Verify audit logs persisted across all new actions
        for (String action : List.of(
                "SESSION_PACKAGE_CREATED",
                "SESSION_PACKAGE_CANCELED",
                "SESSION_CREDIT_CONSUMED",
                "SESSION_CREDIT_REFUNDED"
        )) {
            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", pkgStudentId.toString())
                            .param("action", action)
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        for (String action : List.of("SESSION_MAKEUP_GRANTED", "SESSION_CREDIT_ADJUSTED")) {
            mockMvc.perform(get("/api/admin/audit-logs")
                            .param("studentId", monthlyStudentId.toString())
                            .param("action", action)
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
    }

    @Test
    void managerialReportsOverviewAndExportsFlow() throws Exception {
        String adminBearer = loginAsAdmin("198.51.100.221");

        PublicRegistrationResponse activeStudent = studentService.register(
                registrationRequest("Fernanda Relatório", "11955551191", cleanMedicalHistory()),
                "198.51.100.222",
                "IntegrationTest"
        );
        PublicRegistrationResponse inactiveStudent = studentService.register(
                registrationRequest("Gustavo Churn", "11955551192", cleanMedicalHistory()),
                "198.51.100.223",
                "IntegrationTest"
        );
        studentService.updateStatus(inactiveStudent.studentId(), StudentStatus.INACTIVE);

        LocalDate todaySp = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        String currentMonth = java.time.YearMonth.from(todaySp).toString();

        // Create PAID, OVERDUE and CANCELED payments
        MvcResult paidRes = mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade Paga",
                                  "referenceMonth": "%s",
                                  "amountCents": 35000,
                                  "dueDate": "%s"
                                }
                                """.formatted(activeStudent.studentId(), currentMonth, todaySp)))
                .andExpect(status().isCreated())
                .andReturn();
        String paidId = JsonPath.read(paidRes.getResponse().getContentAsString(), "$.id");
        mockMvc.perform(patch("/api/admin/payments/{id}/pay", paidId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"PIX\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/payments")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade Atrasada",
                                  "referenceMonth": "%s",
                                  "amountCents": 25000,
                                  "dueDate": "%s"
                                }
                                """.formatted(activeStudent.studentId(), currentMonth, todaySp.minusDays(5))))
                .andExpect(status().isCreated());

        // Create COMPLETED session
        MvcResult sessRes = mockMvc.perform(post("/api/admin/sessions")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "%s",
                                  "startTime": "08:00",
                                  "endTime": "09:00"
                                }
                                """.formatted(activeStudent.studentId(), todaySp)))
                .andExpect(status().isCreated())
                .andReturn();
        String sessId = JsonPath.read(sessRes.getResponse().getContentAsString(), "$.id");
        mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", sessId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/reports/overview")
                        .param("months", "6")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthsCount").value(6))
                .andExpect(jsonPath("$.monthlySeries", hasSize(6)))
                .andExpect(jsonPath("$.summary.totalReceivedCents").isNumber())
                .andExpect(jsonPath("$.summary.totalOverdueCents").isNumber())
                .andExpect(jsonPath("$.summary.completedSessionsInPeriod").isNumber())
                .andExpect(jsonPath("$.occupancyHeatmap", hasSize(112))); // 7 days * 16 hours

        MvcResult csvResult = mockMvc.perform(get("/api/admin/reports/export.csv")
                        .param("months", "6")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("text/csv")))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("relatorio-gerencial-")))
                .andReturn();
        assertThat(csvResult.getResponse().getContentAsString()).contains("MK STUDIO");

        MvcResult pdfResult = mockMvc.perform(get("/api/admin/reports/export.pdf")
                        .param("months", "6")
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/pdf")))
                .andReturn();
        byte[] pdfBytes = pdfResult.getResponse().getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void instructorPayoutRuleClosingAuditAndExportsFlow() throws Exception {
        String adminBearer = loginAsAdmin("198.51.100.224");

        // Create an instructor
        MvcResult userRes = mockMvc.perform(post("/api/admin/users")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Camila Repasse",
                                  "email": "camila.repasse@mkstudio.local",
                                  "password": "StrongPassword123!",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String instId = JsonPath.read(userRes.getResponse().getContentAsString(), "$.id");

        // Configure FIXED_PER_SESSION R$ 60,00
        mockMvc.perform(put("/api/admin/payouts/instructors/{id}/rule", instId)
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payoutModel\":\"FIXED_PER_SESSION\",\"payoutFixedCents\":6000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payoutModel").value("FIXED_PER_SESSION"))
                .andExpect(jsonPath("$.payoutFixedCents").value(6000));

        PublicRegistrationResponse student = studentService.register(
                registrationRequest("Igor Repasse", "11955551201", cleanMedicalHistory()),
                "198.51.100.225",
                "IntegrationTest"
        );
        LocalDate todaySp = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
        String currentMonth = java.time.YearMonth.from(todaySp).toString();

        // Create 2 COMPLETED, 1 MISSED, 1 CANCELED session
        for (int i = 0; i < 4; i++) {
            int hour = 7 + i * 2;
            MvcResult sessRes = mockMvc.perform(post("/api/admin/sessions")
                            .header("Authorization", "Bearer " + adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studentId": "%s",
                                      "instructorId": "%s",
                                      "sessionDate": "%s",
                                      "startTime": "%02d:00",
                                      "endTime": "%02d:00"
                                    }
                                    """.formatted(student.studentId(), instId, todaySp, hour, hour + 1)))
                    .andExpect(status().isCreated())
                    .andReturn();
            String sessId = JsonPath.read(sessRes.getResponse().getContentAsString(), "$.id");
            String statusVal = i < 2 ? "COMPLETED" : (i == 2 ? "MISSED" : "CANCELED");
            mockMvc.perform(patch("/api/admin/sessions/{id}/attendance", sessId)
                            .header("Authorization", "Bearer " + adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"%s\"}".formatted(statusVal)))
                    .andExpect(status().isOk());
        }

        // Overview must count strictly 2 completed sessions -> R$ 120,00
        mockMvc.perform(get("/api/admin/payouts/monthly")
                        .param("month", currentMonth)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instructors[?(@.instructorId == '%s')].completedSessionsCount".formatted(instId)).value(hasSize(1)))
                .andExpect(jsonPath("$.instructors[?(@.instructorId == '%s')].totalPayoutCents".formatted(instId)).value(org.hamcrest.Matchers.contains(12000)));

        // Close month (audited)
        MvcResult closeRes = mockMvc.perform(post("/api/admin/payouts/closings")
                        .header("Authorization", "Bearer " + adminBearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "instructorId": "%s",
                                  "referenceMonth": "%s",
                                  "notes": "Fechamento mensal integração"
                                }
                                """.formatted(instId, currentMonth)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.totalPayoutCents").value(12000))
                .andExpect(jsonPath("$.closedByEmail").value("admin@mkstudio.local"))
                .andReturn();
        String closingId = JsonPath.read(closeRes.getResponse().getContentAsString(), "$.id");

        // Mark paid
        mockMvc.perform(patch("/api/admin/payouts/closings/{id}/pay", closingId)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidByName").isNotEmpty());

        // Exports CSV & PDF
        MvcResult csvRes = mockMvc.perform(get("/api/admin/payouts/instructors/{id}/export.csv", instId)
                        .param("month", currentMonth)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("text/csv")))
                .andReturn();
        assertThat(csvRes.getResponse().getContentAsString()).contains("Camila Repasse");

        MvcResult pdfRes = mockMvc.perform(get("/api/admin/payouts/instructors/{id}/export.pdf", instId)
                        .param("month", currentMonth)
                        .header("Authorization", "Bearer " + adminBearer))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, containsString("application/pdf")))
                .andReturn();
        assertThat(new String(pdfRes.getResponse().getContentAsByteArray(), 0, 4, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF");
    }

    @Test
    void studioSettingsPlanCatalogAndDownstreamPropagationFlow() throws Exception {
        String adminBearer = loginAsAdmin("198.51.100.226");
        PublicRegistrationResponse reg = studentService.register(
                registrationRequest("Sofia Config", "11955551211", cleanMedicalHistory()),
                "198.51.100.227",
                "IntegrationTest"
        );
        studentService.updateStatus(reg.studentId(), StudentStatus.ACTIVE);
        jdbcTemplate.update(
                "UPDATE student_anamneses SET created_at = NOW() - INTERVAL '35 days' WHERE student_id = ?",
                reg.studentId()
        );

        try {
            // Update studio policies: 24h cancellation notice & 30d reassessment threshold
            mockMvc.perform(put("/api/admin/settings")
                            .header("Authorization", "Bearer " + adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "studioName": "MK Studio Teste",
                                      "openingTime": "07:00",
                                      "closingTime": "20:00",
                                      "defaultSessionDurationMinutes": 50,
                                      "operatingDays": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"],
                                      "cancellationNoticeHours": 24,
                                      "reassessmentDueDays": 30
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cancellationNoticeHours").value(24))
                    .andExpect(jsonPath("$.reassessmentDueDays").value(30));

            // Credits module reflects updated 24h window
            mockMvc.perform(get("/api/admin/students/{id}/credits", reg.studentId())
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cancellationNoticeHours").value(24));

            // Reassessments-due reflects updated 30-day threshold
            mockMvc.perform(get("/api/admin/students/reassessments-due")
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.studentId == '%s')]".formatted(reg.studentId()), hasSize(1)));

            // Plan catalog CRUD
            MvcResult createdPlan = mockMvc.perform(post("/api/admin/settings/plans")
                            .header("Authorization", "Bearer " + adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "name": "Plano 3x Padrão",
                                      "monthlyFeeCents": 42000,
                                      "defaultDueDay": 10,
                                      "weeklyFrequency": 3,
                                      "description": "Plano trimestral"
                                    }
                                    """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.name").value("Plano 3x Padrão"))
                    .andReturn();
            String planId = JsonPath.read(createdPlan.getResponse().getContentAsString(), "$.id");

            mockMvc.perform(get("/api/admin/settings/plans")
                            .param("onlyActive", "true")
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == '%s')]".formatted(planId), hasSize(1)));

            mockMvc.perform(put("/api/admin/settings/plans/{id}", planId)
                            .header("Authorization", "Bearer " + adminBearer)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {
                                      "name": "Plano 3x Atualizado",
                                      "monthlyFeeCents": 45000,
                                      "defaultDueDay": 15,
                                      "weeklyFrequency": 3,
                                      "active": false
                                    }
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(false));

            mockMvc.perform(delete("/api/admin/settings/plans/{id}", planId)
                            .header("Authorization", "Bearer " + adminBearer))
                    .andExpect(status().isNoContent());
        } finally {
            // Restore singleton defaults so other tests in this class are unaffected
            jdbcTemplate.update("""
                    UPDATE studio_settings
                    SET studio_name = 'MK Studio Personal Training',
                        opening_time = '06:00:00',
                        closing_time = '21:00:00',
                        default_session_duration_minutes = 60,
                        operating_days = 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY',
                        cancellation_notice_hours = 12,
                        reassessment_due_days = 60
                    WHERE id = 1
                    """);
        }
    }

    private String loginAsAdmin(String remoteAddr) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr(remoteAddr);
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mkstudio.local\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static PublicRegistrationRequest registrationRequest(
            String fullName,
            String phone,
            MedicalHistory medicalHistory
    ) {
        return new PublicRegistrationRequest(
                new PublicRegistrationRequest.PersonalData(
                        fullName,
                        LocalDate.of(1994, 4, 20),
                        Gender.FEMALE,
                        phone,
                        "aluno@exemplo.com",
                        new PublicRegistrationRequest.AddressData(
                                "12970-000", "Rua Principal", "100", null, "Centro", "Piracaia", "SP"
                        )
                ),
                new PublicRegistrationRequest.EmergencyContact("Contato", "Familiar", "(11) 3333-4444"),
                medicalHistory,
                new PhysicalActivityHistory(
                        true, "2 anos", true, "Musculação", 3, null, YesNoDetail.no()
                ),
                new PublicRegistrationRequest.GoalsAndExpectations(
                        PrimaryGoal.MUSCLE_HYPERTROPHY, null, null, "Pernas", "Manhãs", 4
                ),
                new PublicRegistrationRequest.PhysicalAssessment(
                        new BigDecimal("65.0"),
                        new BigDecimal("168.0"),
                        new BigDecimal("22.0"),
                        new BigDecimal("28.0"),
                        "120/80",
                        68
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

    private static MedicalHistory cleanMedicalHistory() {
        return new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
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
    }

    private static MedicalHistory medicalHistoryWithAlerts() {
        return new MedicalHistory(
                new MedicalHistory.CurrentConditions(
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(),
                        YesNoDetail.no(), new YesNoDetail(true, "Joelho direito"), YesNoDetail.no(),
                        YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no(), YesNoDetail.no()
                ),
                new MedicalHistory.FamilyHistory(false, false, false, YesNoDetail.no(), null),
                new MedicalHistory.LifestyleHabits(
                        false, false, false, SleepQuality.GOOD, new BigDecimal("7.0"), StressLevel.LOW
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
