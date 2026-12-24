package com.mkstudio.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.mkstudio.audit.AdminAuditLogController;
import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.billing.AdminBillingController;
import com.mkstudio.billing.BillingService;
import com.mkstudio.billing.PaymentMethod;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.dto.MonthlyBillingSummaryResponse;
import com.mkstudio.billing.dto.PaymentResponse;
import com.mkstudio.billing.pix.PixKeyQrCodeService;
import com.mkstudio.billing.pix.StudioPixSettingsResponse;
import com.mkstudio.auth.AccountLockedException;
import com.mkstudio.auth.AuthController;
import com.mkstudio.auth.AuthCookieService;
import com.mkstudio.auth.AuthMessageResponse;
import com.mkstudio.auth.AuthService;
import com.mkstudio.auth.AuthSessionResult;
import com.mkstudio.auth.LoginResponse;
import com.mkstudio.auth.PasswordChangeSessionResult;
import com.mkstudio.common.GlobalExceptionHandler;
import com.mkstudio.config.SecurityConfig;
import com.mkstudio.credits.AdminStudentCreditsController;
import com.mkstudio.credits.SessionCreditService;
import com.mkstudio.credits.SessionPackageStatus;
import com.mkstudio.credits.dto.SessionPackageResponse;
import com.mkstudio.credits.dto.StudentCreditsSummaryResponse;
import com.mkstudio.health.HealthController;
import com.mkstudio.observability.RequestIdFilter;
import com.mkstudio.payout.AdminPayoutController;
import com.mkstudio.payout.InstructorPayoutExportService;
import com.mkstudio.payout.InstructorPayoutService;
import com.mkstudio.payout.PayoutClosingStatus;
import com.mkstudio.payout.PayoutModel;
import com.mkstudio.payout.dto.InstructorPayoutSummaryResponse;
import com.mkstudio.payout.dto.MonthlyPayoutOverviewResponse;
import com.mkstudio.payout.dto.PayoutClosingResponse;
import com.mkstudio.photo.AdminEvolutionPhotoController;
import com.mkstudio.photo.EvolutionPhotoAngle;
import com.mkstudio.photo.EvolutionPhotoService;
import com.mkstudio.photo.dto.EvolutionPhotoResponse;
import com.mkstudio.portal.StudentPortalAuthController;
import com.mkstudio.portal.StudentPortalAuthService;
import com.mkstudio.portal.StudentPortalController;
import com.mkstudio.portal.StudentPortalService;
import com.mkstudio.reminder.AdminReminderController;
import com.mkstudio.reminder.ReminderService;
import com.mkstudio.reminder.dto.ReminderRunSummaryResponse;
import com.mkstudio.portal.dto.StudentBillingResponse;
import com.mkstudio.portal.dto.StudentEvolutionResponse;
import com.mkstudio.portal.dto.StudentLoginResponse;
import com.mkstudio.portal.dto.StudentPixInfoResponse;
import com.mkstudio.portal.dto.StudentPortalProfile;
import com.mkstudio.portal.dto.StudentScheduleResponse;
import com.mkstudio.portal.dto.StudentSessionResult;
import com.mkstudio.portal.dto.StudentWorkoutsResponse;
import com.mkstudio.report.AdminReportController;
import com.mkstudio.report.ManagerialReportExportService;
import com.mkstudio.report.ManagerialReportService;
import com.mkstudio.report.dto.ManagerialReportResponse;
import com.mkstudio.report.dto.ManagerialReportSummaryResponse;
import jakarta.servlet.http.Cookie;
import com.mkstudio.schedule.AdminTrainingSessionController;
import com.mkstudio.schedule.SessionMutationScope;
import com.mkstudio.schedule.TrainingSessionService;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.schedule.dto.StudentAttendanceSummaryResponse;
import com.mkstudio.schedule.dto.TrainingSessionResponse;
import com.mkstudio.settings.AdminStudioSettingsController;
import com.mkstudio.settings.StudioSettingsService;
import com.mkstudio.settings.dto.PlanTemplateResponse;
import com.mkstudio.settings.dto.StudioSettingsResponse;
import com.mkstudio.student.AdminStudentController;
import com.mkstudio.student.Gender;
import com.mkstudio.student.PrimaryGoal;
import com.mkstudio.student.PublicRegistrationController;
import com.mkstudio.student.StudentService;
import com.mkstudio.student.StudentStatus;
import com.mkstudio.student.dto.PagedResponse;
import com.mkstudio.student.dto.ReassessmentDueStudentResponse;
import com.mkstudio.student.dto.StudentDataExportResponse;
import com.mkstudio.student.dto.StudentDataExportResult;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.dto.StudentPdfResult;
import com.mkstudio.student.dto.StudentSummaryCountsResponse;
import com.mkstudio.terms.TermsController;
import com.mkstudio.user.AdminUserController;
import com.mkstudio.user.AdminUserService;
import com.mkstudio.user.UserRole;
import com.mkstudio.user.dto.UserSummaryResponse;
import com.mkstudio.workout.AdminWorkoutController;
import com.mkstudio.workout.WorkoutService;
import com.mkstudio.workout.dto.WorkoutExerciseLogResponse;
import com.mkstudio.workout.dto.WorkoutPlanResponse;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {
        HealthController.class,
        TermsController.class,
        AuthController.class,
        PublicRegistrationController.class,
        AdminStudentController.class,
        AdminAuditLogController.class,
        AdminUserController.class,
        AdminTrainingSessionController.class,
        AdminBillingController.class,
        AdminWorkoutController.class,
        AdminEvolutionPhotoController.class,
        StudentPortalAuthController.class,
        StudentPortalController.class,
        AdminReminderController.class,
        AdminStudentCreditsController.class,
        AdminReportController.class,
        AdminPayoutController.class,
        AdminStudioSettingsController.class
})
@Import({
        SecurityConfig.class,
        ClientIpResolver.class,
        GlobalExceptionHandler.class,
        RequestIdFilter.class,
        AuthCookieService.class
})
@TestPropertySource(properties = {
        "app.rate-limit.login.max-requests=2",
        "app.rate-limit.login.window-minutes=5",
        "app.rate-limit.student-otp-request.max-requests=2",
        "app.rate-limit.student-otp-request.window-minutes=10",
        "app.rate-limit.student-otp-verify.max-requests=2",
        "app.rate-limit.student-otp-verify.window-minutes=10"
})
class SecurityWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private StudentService studentService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private AdminUserService adminUserService;

    @MockitoBean
    private TrainingSessionService trainingSessionService;

    @MockitoBean
    private BillingService billingService;

    @MockitoBean
    private WorkoutService workoutService;

    @MockitoBean
    private EvolutionPhotoService evolutionPhotoService;

    @MockitoBean
    private StudentPortalAuthService studentPortalAuthService;

    @MockitoBean
    private StudentPortalService studentPortalService;

    @MockitoBean
    private PixKeyQrCodeService pixKeyQrCodeService;

    @MockitoBean
    private ReminderService reminderService;

    @MockitoBean
    private SessionCreditService sessionCreditService;

    @MockitoBean
    private ManagerialReportService managerialReportService;

    @MockitoBean
    private ManagerialReportExportService managerialReportExportService;

    @MockitoBean
    private InstructorPayoutService instructorPayoutService;

    @MockitoBean
    private InstructorPayoutExportService instructorPayoutExportService;

    @MockitoBean
    private StudioSettingsService studioSettingsService;

    @Test
    void publicHealthEndpointIsAccessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(head("/api/health"))
                .andExpect(status().isOk());
    }

    @Test
    void publicTermsEndpointIsAccessibleWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/public/terms/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").isNotEmpty());
    }

    @Test
    void publicLoginEndpointIsAccessibleWithoutAuthAndSetsSessionCookies() throws Exception {
        when(authService.loginWithSession(any())).thenReturn(stubSessionResult());

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.1");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mkstudio.local\",\"password\":\"admin123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("fake-token"))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("mk_access_token=fake-token"))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("mk_refresh_token=fake-refresh-token"))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("mk_csrf_token="))))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("HttpOnly"))));
    }

    @Test
    void adminEndpointsReturn401WithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/admin/students/summary"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/admin/students/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminEndpointsReturn403WithoutAdminScope() throws Exception {
        mockMvc.perform(get("/api/admin/students/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/students/{id}", UUID.randomUUID())
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminEndpointsAllowJwtWithAdminScope() throws Exception {
        when(studentService.getSummary()).thenReturn(new StudentSummaryCountsResponse(10, 2, 7, 1, 3));

        mockMvc.perform(get("/api/admin/students/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(10));

        mockMvc.perform(delete("/api/admin/students/{id}", UUID.randomUUID())
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void unknownRouteRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/unknown-route"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void corsPreflightAllowsConfiguredOriginWithCredentialsAndCsrfHeader() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "X-XSRF-TOKEN"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"))
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("X-XSRF-TOKEN")));
    }

    @Test
    void unauthenticatedAdminRequestStillReturnsRequestId() throws Exception {
        mockMvc.perform(get("/api/admin/students").header("X-Request-Id", "req-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Request-Id", "req-401"));
    }

    @Test
    void corsAllowsAndExposesRequestIdHeader() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "X-Request-Id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Headers", containsString("X-Request-Id")));

        mockMvc.perform(get("/api/health").header("Origin", "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("X-Request-Id")));
    }

    @Test
    void rateLimitReturns429WithRetryAfterAndCorsHeaders() throws Exception {
        when(authService.loginWithSession(any())).thenReturn(stubSessionResult());

        String body = "{\"email\":\"admin@mkstudio.local\",\"password\":\"admin123\"}";
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.77");
                                return req;
                            })
                            .header("Origin", "http://localhost:5173")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.77");
                            return req;
                        })
                        .header("Origin", "http://localhost:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Retry-After")))
                .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    void adminPdfEndpointRequiresAdminScopeAndReturnsPdfWithCorsExposedHeader() throws Exception {
        UUID studentId = UUID.randomUUID();

        mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());

        when(studentService.exportPdf(studentId))
                .thenReturn(new StudentPdfResult("%PDF-1.4\n".getBytes(), "anamnese-maria.pdf"));

        mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .header("Origin", "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("anamnese-maria.pdf")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Content-Disposition")));
    }

    @Test
    void adminAuditLogsEndpointRequiresAdminScope() throws Exception {
        mockMvc.perform(get("/api/admin/audit-logs"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());

        when(auditLogService.list(null, null, 0, 20))
                .thenReturn(new PagedResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/admin/audit-logs")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void studentHealthAccessAndMutationsRecordAuditLogs() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID adminId = UUID.randomUUID();

        mockMvc.perform(get("/api/admin/students/{id}", studentId)
                        .with(jwt()
                                .jwt(j -> j.subject(adminId.toString())
                                        .claim("email", "personal@mkstudio.com")
                                        .claim("name", "Personal MK"))
                                .authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        verify(auditLogService).record(
                eq(AuditAction.STUDENT_VIEWED),
                eq(studentId),
                isNull(),
                argThat(actor -> adminId.equals(actor.userId())
                        && "personal@mkstudio.com".equals(actor.email())
                        && "Personal MK".equals(actor.name())),
                isNull()
        );

        when(studentService.exportPdf(studentId))
                .thenReturn(new StudentPdfResult("%PDF-1.4\n".getBytes(), "anamnese.pdf"));

        mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        verify(auditLogService).record(
                eq(AuditAction.STUDENT_PDF_EXPORTED),
                eq(studentId),
                isNull(),
                any(),
                eq("filename=anamnese.pdf")
        );

        mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());

        verify(auditLogService).record(
                eq(AuditAction.STUDENT_DELETED),
                eq(studentId),
                isNull(),
                any(),
                isNull()
        );
    }

    @Test
    void adminReassessmentEndpointsRequireAdminScopeAndRecordAuditLog() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID anamnesisId = UUID.randomUUID();

        mockMvc.perform(get("/api/admin/students/{id}/anamnesis", studentId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\":62.8}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students/{id}/anamnesis", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\":62.8}"))
                .andExpect(status().isForbidden());

        when(studentService.listAnamnesisHistory(studentId)).thenReturn(List.of());
        mockMvc.perform(get("/api/admin/students/{id}/anamnesis", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());

        StudentDetailResponse createdResponse = new StudentDetailResponse(
                studentId,
                "Maria Silva",
                LocalDate.of(1995, 5, 10),
                31,
                Gender.FEMALE,
                "11987654321",
                "maria@exemplo.com",
                null,
                null,
                StudentStatus.ACTIVE,
                Instant.now(),
                Instant.now(),
                new StudentDetailResponse.AnamnesisDetailResponse(
                        anamnesisId,
                        null,
                        null,
                        PrimaryGoal.MUSCLE_HYPERTROPHY,
                        null,
                        null,
                        null,
                        "Manhãs",
                        4,
                        new StudentDetailResponse.AssessmentResponse(
                                new BigDecimal("62.8"), null, null, null, null, null, "Reavaliação"
                        ),
                        false,
                        0,
                        List.of(),
                        null,
                        Instant.now(),
                        Instant.now()
                ),
                null,
                null,
                null
        );

        when(studentService.createReassessment(eq(studentId), any())).thenReturn(createdResponse);

        mockMvc.perform(post("/api/admin/students/{id}/anamnesis", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"weightKg\":62.8,\"professionalNotes\":\"Reavaliação\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.latestAnamnesis.id").value(anamnesisId.toString()))
                .andExpect(jsonPath("$.latestAnamnesis.physicalAssessment.weightKg").value(62.8));

        verify(auditLogService).record(
                eq(AuditAction.REASSESSMENT_CREATED),
                eq(studentId),
                eq(anamnesisId),
                any(),
                isNull()
        );
    }

    @Test
    void passwordEndpointsEnforceAuthenticationAndAllowPublicResetFlow() throws Exception {
        mockMvc.perform(post("/api/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"admin123\",\"newPassword\":\"NovaSenha123\"}"))
                .andExpect(status().isUnauthorized());

        when(authService.changePasswordWithSession(any(), any()))
                .thenReturn(new PasswordChangeSessionResult(
                        new AuthMessageResponse("Senha alterada com sucesso."),
                        stubSessionResult()
                ));

        mockMvc.perform(post("/api/auth/change-password")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"admin123\",\"newPassword\":\"NovaSenha123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Senha alterada com sucesso."));

        when(authService.requestPasswordReset(any()))
                .thenReturn(new AuthMessageResponse("Instruções enviadas."));

        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"personal@mkstudio.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Instruções enviadas."));

        when(authService.resetPassword(any()))
                .thenReturn(new AuthMessageResponse("Senha redefinida com sucesso."));

        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"tok-123\",\"newPassword\":\"NovaSenha123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Senha redefinida com sucesso."));
    }

    @Test
    void adminDataExportEndpointRequiresAdminScopeAndRecordsAuditLog() throws Exception {
        UUID studentId = UUID.randomUUID();

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_USER"))))
                .andExpect(status().isForbidden());

        StudentDataExportResponse payload = new StudentDataExportResponse(
                "1.0",
                "LGPD (Lei 13.709/2018)",
                Instant.now(),
                new StudentDataExportResponse.DataControllerInfo("MK Studio", "Piracaia - SP"),
                new StudentDataExportResponse.StudentPersonalExport(
                        studentId, "Maria Silva", LocalDate.of(1995, 5, 10), 31,
                        Gender.FEMALE, "11987654321", "maria@exemplo.com",
                        null, null, StudentStatus.ACTIVE, Instant.now(), Instant.now()
                ),
                List.of(),
                List.of()
        );
        when(studentService.exportStudentData(studentId))
                .thenReturn(new StudentDataExportResult(payload, "dados-titular-maria-silva.json"));

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .header("Origin", "http://localhost:5173"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", containsString("application/json")))
                .andExpect(header().string("Content-Disposition", containsString("dados-titular-maria-silva.json")))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Content-Disposition")))
                .andExpect(jsonPath("$.schemaVersion").value("1.0"))
                .andExpect(jsonPath("$.student.fullName").value("Maria Silva"));

        verify(auditLogService).record(
                eq(AuditAction.STUDENT_DATA_EXPORTED),
                eq(studentId),
                isNull(),
                any(),
                eq("filename=dados-titular-maria-silva.json")
        );
    }

    @Test
    void responsesIncludeHardenedSecurityHeaders() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string(
                        "Content-Security-Policy",
                        "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"
                ))
                .andExpect(header().string(
                        "Permissions-Policy",
                        "camera=(), microphone=(), geolocation=(), payment=(), usb=()"
                ))
                .andExpect(header().doesNotExist("Strict-Transport-Security"));

        mockMvc.perform(get("/api/health")
                        .with(req -> {
                            req.setSecure(true);
                            return req;
                        }))
                .andExpect(status().isOk())
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")))
                .andExpect(header().string("Strict-Transport-Security", containsString("includeSubDomains")));
    }

    @Test
    void lockedAccountReturns423WithRetryAfterAndCorsHeaders() throws Exception {
        when(authService.loginWithSession(any()))
                .thenThrow(new AccountLockedException("Conta temporariamente bloqueada.", 900L));

        mockMvc.perform(post("/api/auth/login")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.88");
                            return req;
                        })
                        .header("Origin", "http://localhost:5173")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@mkstudio.local\",\"password\":\"errada\"}"))
                .andExpect(status().isLocked())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Expose-Headers", containsString("Retry-After")))
                .andExpect(jsonPath("$.status").value(423))
                .andExpect(jsonPath("$.message").value("Conta temporariamente bloqueada."));
    }

    @Test
    void instructorScopeAllowsReadOnlyStudentEndpointsAndBlocksAdminOnlyRoutes() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        when(studentService.getSummary()).thenReturn(new StudentSummaryCountsResponse(1, 0, 1, 0, 0));
        when(studentService.list(any(), any(), eq(false), eq(0), eq(20)))
                .thenReturn(new PagedResponse<>(List.of(), 0, 20, 0L, 0));

        mockMvc.perform(get("/api/admin/students/summary")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/students")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/students/{id}/pdf", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/students/{id}/export", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/students/{id}", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/students/{id}", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/students/{id}/training-notes/{noteId}", studentId, noteId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/audit-logs")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminUsersEndpointsRequireAuthenticationAndAdminScope() throws Exception {
        UUID userId = UUID.randomUUID();
        UserSummaryResponse summary = new UserSummaryResponse(
                userId,
                "Camila Instrutora",
                "camila@mkstudio.local",
                UserRole.INSTRUCTOR,
                true,
                Instant.now()
        );
        when(adminUserService.listUsers()).thenReturn(List.of(summary));
        when(adminUserService.createUser(any())).thenReturn(summary);
        when(adminUserService.updateUser(eq(userId), any(), any())).thenReturn(summary);

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("INSTRUCTOR"));

        mockMvc.perform(post("/api/admin/users")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Camila Instrutora",
                                  "email": "camila@mkstudio.local",
                                  "password": "Password123",
                                  "role": "INSTRUCTOR"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("camila@mkstudio.local"));

        mockMvc.perform(patch("/api/admin/users/{id}", userId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk());
    }

    @Test
    void sessionsEndpointsEnforceRbacBetweenAdminAndInstructor() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        TrainingSessionResponse sample = new TrainingSessionResponse(
                sessionId,
                studentId,
                "Maria Silva",
                "11987654321",
                UUID.randomUUID(),
                "Camila",
                null,
                LocalDate.of(2026, 12, 15),
                java.time.LocalTime.of(9, 0),
                java.time.LocalTime.of(10, 0),
                TrainingSessionStatus.COMPLETED,
                null,
                Instant.now(),
                "Personal MK",
                Instant.now(),
                Instant.now()
        );
        when(trainingSessionService.listRange(any(), any(), any(), any())).thenReturn(List.of(sample));
        when(trainingSessionService.getStudentAttendance(studentId))
                .thenReturn(new StudentAttendanceSummaryResponse(0, 1, 0, 0, 100.0, List.of(sample)));
        when(trainingSessionService.updateAttendance(eq(sessionId), any(), any())).thenReturn(sample);
        when(trainingSessionService.create(any(), any())).thenReturn(sample);
        when(trainingSessionService.delete(sessionId, SessionMutationScope.SINGLE))
                .thenReturn(new TrainingSessionService.DeleteSessionResult(studentId, null, 1));

        mockMvc.perform(get("/api/admin/sessions"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/sessions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].studentFullName").value("Maria Silva"));

        mockMvc.perform(get("/api/admin/sessions/students/{studentId}", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attendanceRatePercent").value(100.0));

        mockMvc.perform(patch("/api/admin/sessions/{sessionId}/attendance", sessionId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/sessions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/sessions/{sessionId}", sessionId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/sessions/{sessionId}", sessionId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/sessions/recurring")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/sessions/{sessionId}/cancel-future", sessionId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/sessions")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "sessionDate": "2026-12-15",
                                  "startTime": "09:00",
                                  "endTime": "10:00"
                                }
                                """.formatted(studentId)))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/admin/sessions/{sessionId}", sessionId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void paymentsEndpointsRequireAdminScopeAndRejectInstructors() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        PaymentResponse sample = new PaymentResponse(
                paymentId,
                studentId,
                "Maria Silva",
                "11987654321",
                "Mensalidade Dezembro",
                "2026-12",
                35000,
                LocalDate.of(2026, 12, 10),
                PaymentStatus.PAID,
                false,
                PaymentMethod.PIX,
                Instant.now(),
                null,
                "Personal MK",
                Instant.now(),
                Instant.now(),
                "MKTEST",
                "000201TEST",
                "data:image/svg+xml;base64,AA=="
        );
        when(billingService.getMonthlyBilling(any(), any(), any()))
                .thenReturn(new MonthlyBillingSummaryResponse("2026-12", 1, 1, 0, 0, 0, 35000, 35000, 0, 0, List.of(sample)));
        when(billingService.create(any(), any())).thenReturn(sample);
        when(billingService.delete(paymentId)).thenReturn(studentId);

        mockMvc.perform(get("/api/admin/payments"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/payments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/payments/students/{studentId}", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/payments/generate-monthly")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"referenceMonth\":\"2026-12\",\"dryRun\":true}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/students/{id}/billing-plan", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planName\":\"Plano 3x\",\"monthlyFeeCents\":35000,\"billingDueDay\":10}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/payments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receivedAmountCents").value(35000));

        mockMvc.perform(post("/api/admin/payments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "description": "Mensalidade Dezembro",
                                  "referenceMonth": "2026-12",
                                  "amountCents": 35000,
                                  "dueDate": "2026-12-10"
                                }
                                """.formatted(studentId)))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/admin/payments/{paymentId}", paymentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void cookieAuthAndCsrfDoubleSubmitProtectionEnforcedOnMutatingRoutes() throws Exception {
        String signedJwt = mintSignedJwt("ADMIN");
        when(authService.getCurrentUser(any())).thenReturn(stubLoginResponse().user());
        when(authService.refreshSession("valid-refresh")).thenReturn(stubSessionResult());
        when(authService.refreshSession("revoked-refresh"))
                .thenThrow(new BadCredentialsException("Sessão invalidada por segurança."));

        // GET /api/auth/me aceita cookie HttpOnly mk_access_token e garante mk_csrf_token
        mockMvc.perform(get("/api/auth/me")
                        .cookie(new Cookie(AuthCookieService.ACCESS_TOKEN_COOKIE, signedJwt)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@mkstudio.local"))
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("mk_csrf_token="))));

        // Mutação autenticada por cookie sem header X-XSRF-TOKEN é bloqueada com 403
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(
                                new Cookie(AuthCookieService.ACCESS_TOKEN_COOKIE, signedJwt),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-123")
                        ))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("CSRF")));

        // Refresh com token e CSRF válidos rotaciona os cookies
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, "valid-refresh"),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-123")
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, "csrf-123"))
                .andExpect(status().isOk())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("mk_refresh_token=fake-refresh-token"))));

        // Refresh rejeitado limpa os cookies de sessão
        mockMvc.perform(post("/api/auth/refresh")
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, "revoked-refresh"),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-123")
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, "csrf-123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("Max-Age=0"))));

        // Logout com CSRF válido revoga sessão e limpa todos os cookies
        mockMvc.perform(post("/api/auth/logout")
                        .cookie(
                                new Cookie(AuthCookieService.REFRESH_TOKEN_COOKIE, "valid-refresh"),
                                new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-123")
                        )
                        .header(AuthCookieService.CSRF_HEADER_NAME, "csrf-123"))
                .andExpect(status().isOk())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString("Max-Age=0"))));
    }

    @Test
    void workoutEndpointsAllowInstructorReadWriteButRestrictDeleteToAdmin() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID planId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        UUID logId = UUID.randomUUID();

        WorkoutPlanResponse stubPlan = new WorkoutPlanResponse(
                planId, studentId, "A", "Superiores", null, true, 0, "Admin",
                Instant.now(), Instant.now(), List.of()
        );
        WorkoutExerciseLogResponse stubLog = new WorkoutExerciseLogResponse(
                logId, exerciseId, "Supino", "A", LocalDate.of(2026, 12, 20),
                4, "10", new BigDecimal("40.00"), null, "Camila", Instant.now()
        );

        when(workoutService.listPlans(studentId)).thenReturn(List.of(stubPlan));
        when(workoutService.createPlan(eq(studentId), any(), any())).thenReturn(stubPlan);
        when(workoutService.updatePlan(eq(studentId), eq(planId), any(), any())).thenReturn(stubPlan);
        when(workoutService.duplicatePlan(eq(studentId), eq(planId), any())).thenReturn(stubPlan);
        when(workoutService.listExerciseLogs(studentId, planId, exerciseId)).thenReturn(List.of(stubLog));
        when(workoutService.logExerciseLoad(eq(studentId), eq(planId), eq(exerciseId), any(), any()))
                .thenReturn(stubLog);

        String planBody = """
                {
                  "divisionLabel": "A",
                  "title": "Superiores",
                  "exercises": [
                    { "name": "Supino reto", "setsCount": 4, "repsTarget": "8-10" }
                  ]
                }
                """;
        String logBody = """
                {
                  "performedDate": "2026-12-20",
                  "setsCompleted": 4,
                  "repsPerformed": "10",
                  "loadKg": 40.0
                }
                """;

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/admin/students/{id}/workouts", studentId))
                .andExpect(status().isUnauthorized());

        // INSTRUCTOR allowed on GET/POST/PUT/duplicate/logs
        mockMvc.perform(get("/api/admin/students/{id}/workouts", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].divisionLabel").value("A"));

        mockMvc.perform(post("/api/admin/students/{id}/workouts", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(planBody))
                .andExpect(status().isCreated());

        mockMvc.perform(put("/api/admin/students/{id}/workouts/{planId}", studentId, planId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(planBody))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/students/{id}/workouts/{planId}/duplicate", studentId, planId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs",
                        studentId, planId, exerciseId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs",
                        studentId, planId, exerciseId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(logBody))
                .andExpect(status().isCreated());

        // INSTRUCTOR forbidden on DELETE
        mockMvc.perform(delete("/api/admin/students/{id}/workouts/{planId}", studentId, planId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs/{logId}",
                        studentId, planId, exerciseId, logId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        // ADMIN allowed on DELETE
        mockMvc.perform(delete("/api/admin/students/{id}/workouts/{planId}", studentId, planId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/admin/students/{id}/workouts/{planId}/exercises/{exId}/logs/{logId}",
                        studentId, planId, exerciseId, logId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void evolutionPhotoEndpointsAllowInstructorReadUploadButRestrictDeleteToAdmin() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID photoId = UUID.randomUUID();
        EvolutionPhotoResponse stub = new EvolutionPhotoResponse(
                photoId, studentId, LocalDate.of(2026, 12, 23), EvolutionPhotoAngle.FRONT,
                null, "image/png", 12, "Camila", Instant.now(),
                "/admin/students/" + studentId + "/evolution-photos/" + photoId + "/content?expires=9999999999&sig=ok",
                Instant.now().plusSeconds(300)
        );
        when(evolutionPhotoService.list(studentId)).thenReturn(List.of(stub));
        when(evolutionPhotoService.upload(eq(studentId), any(), any(), any(), any(), any())).thenReturn(stub);
        when(evolutionPhotoService.loadSignedContent(eq(studentId), eq(photoId), eq(9999999999L), eq("ok"), any()))
                .thenReturn(new EvolutionPhotoService.PhotoContentResult(new byte[]{1, 2, 3}, "image/png"));

        mockMvc.perform(get("/api/admin/students/{id}/evolution-photos", studentId))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students/{id}/evolution-photos", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].angle").value("FRONT"));

        mockMvc.perform(multipart("/api/admin/students/{id}/evolution-photos", studentId)
                        .file("file", new byte[]{1, 2, 3})
                        .param("takenDate", "2026-12-23")
                        .param("angle", "FRONT")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/admin/students/{id}/evolution-photos/{photoId}/content", studentId, photoId)
                        .param("expires", "9999999999")
                        .param("sig", "ok")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));

        mockMvc.perform(delete("/api/admin/students/{id}/evolution-photos/{photoId}", studentId, photoId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/admin/students/{id}/evolution-photos/{photoId}", studentId, photoId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    @Test
    void reassessmentsDueEndpointAllowsInstructorAndAdminAndRequiresAuth() throws Exception {
        UUID studentId = UUID.randomUUID();
        when(studentService.listReassessmentsDue(null)).thenReturn(List.of(
                new ReassessmentDueStudentResponse(
                        studentId, "Carlos Silva", "11988887777",
                        Instant.now().minusSeconds(75 * 86400L), 75, 60, false
                )
        ));

        mockMvc.perform(get("/api/admin/students/reassessments-due"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].daysSinceLastAssessment").value(75))
                .andExpect(jsonPath("$[0].overdue90Days").value(false));

        mockMvc.perform(get("/api/admin/students/reassessments-due")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Carlos Silva"));
    }

    @Test
    void studentPortalEnforcesStrictRoleCookieAndCsrfIsolation() throws Exception {
        UUID studentId = UUID.randomUUID();
        StudentPortalProfile profile = new StudentPortalProfile(
                studentId, "Maria Aluna", "11987654321", "maria@exemplo.com",
                StudentStatus.ACTIVE, "Personal 3x", 45000, (short) 10, "STUDENT"
        );
        StudentSessionResult studentSession = new StudentSessionResult(
                new StudentLoginResponse("student-tok", "Bearer", 900, profile),
                "student-refresh-tok"
        );

        when(studentPortalAuthService.getCurrentStudent(any())).thenReturn(profile);
        when(studentPortalAuthService.refreshSession(any())).thenReturn(studentSession);

        // Unauthenticated -> 401
        mockMvc.perform(get("/api/student/me"))
                .andExpect(status().isUnauthorized());

        // ADMIN and INSTRUCTOR -> 403 on student routes
        mockMvc.perform(get("/api/student/me")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/student/me")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        // STUDENT -> 403 on all admin/staff routes and /api/auth/me + /api/auth/change-password
        var studentAuth = jwt()
                .jwt(j -> j.subject(studentId.toString()).claim("studentId", studentId.toString()).claim("scope", "STUDENT"))
                .authorities(new SimpleGrantedAuthority("SCOPE_STUDENT"));
        mockMvc.perform(get("/api/admin/students").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/students/{id}", studentId).with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/students/{id}/workouts", studentId).with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/sessions").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payments").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/audit-logs").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/auth/me").with(studentAuth)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old\",\"newPassword\":\"newpass1\"}")
                        .with(studentAuth))
                .andExpect(status().isForbidden());

        // STUDENT -> 200 on /api/student/me via Bearer and via mk_student_access_token cookie
        mockMvc.perform(get("/api/student/me").with(studentAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value(studentId.toString()))
                .andExpect(jsonPath("$.role").value("STUDENT"));

        String signedStudentJwt = mintSignedJwt("STUDENT");
        String signedAdminJwt = mintSignedJwt("ADMIN");

        mockMvc.perform(get("/api/student/me")
                        .cookie(new Cookie(AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE, signedStudentJwt)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STUDENT"));

        // Cookie isolation: admin cookie does not authenticate /api/student/me, student cookie does not authenticate /api/admin/**
        mockMvc.perform(get("/api/student/me")
                        .cookie(new Cookie(AuthCookieService.ACCESS_TOKEN_COOKIE, signedAdminJwt)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/students")
                        .cookie(new Cookie(AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE, signedStudentJwt)))
                .andExpect(status().isUnauthorized());

        // CSRF double-submit required on student refresh & logout when student cookies exist
        mockMvc.perform(post("/api/student/auth/refresh")
                        .cookie(new Cookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE, "r1"))
                        .cookie(new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-1")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/student/auth/refresh")
                        .cookie(new Cookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE, "r1"))
                        .cookie(new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-1"))
                        .header(AuthCookieService.CSRF_HEADER_NAME, "csrf-1"))
                .andExpect(status().isOk())
                .andExpect(header().stringValues(HttpHeaders.SET_COOKIE,
                        hasItem(containsString(AuthCookieService.STUDENT_ACCESS_TOKEN_COOKIE + "="))));

        mockMvc.perform(post("/api/student/auth/logout")
                        .cookie(new Cookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE, "r1"))
                        .cookie(new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-1")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/student/auth/logout")
                        .cookie(new Cookie(AuthCookieService.STUDENT_REFRESH_TOKEN_COOKIE, "r1"))
                        .cookie(new Cookie(AuthCookieService.CSRF_TOKEN_COOKIE, "csrf-1"))
                        .header(AuthCookieService.CSRF_HEADER_NAME, "csrf-1"))
                .andExpect(status().isOk());

        // Student portal feature endpoints enforce SCOPE_STUDENT strictly
        when(studentPortalService.getWorkouts(any())).thenReturn(new StudentWorkoutsResponse(List.of(), List.of()));
        when(studentPortalService.getSchedule(any())).thenReturn(
                new StudentScheduleResponse(12, 0, 0, 0, 0, List.of(), List.of())
        );
        when(studentPortalService.getEvolution(any())).thenReturn(new StudentEvolutionResponse(List.of()));
        when(studentPortalService.getBilling(any())).thenReturn(new StudentBillingResponse(
                "Personal 3x", 45000, (short) 10,
                new StudentPixInfoResponse("pix@mkstudio.com.br", "EMAIL", "MK STUDIO", "PIRACAIA", ""),
                0, 0, 0, 0, List.of()
        ));

        for (String endpoint : List.of(
                "/api/student/workouts",
                "/api/student/sessions",
                "/api/student/evolution",
                "/api/student/billing"
        )) {
            mockMvc.perform(get(endpoint)).andExpect(status().isUnauthorized());
            mockMvc.perform(get(endpoint).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(endpoint).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(endpoint).with(studentAuth)).andExpect(status().isOk());
        }
    }

    @Test
    void pixSettingsAndIssueEndpointsRequireAdminScope() throws Exception {
        UUID paymentId = UUID.randomUUID();
        when(pixKeyQrCodeService.getSettings()).thenReturn(new StudioPixSettingsResponse(
                "pix@mkstudio.com.br", "EMAIL", "MK STUDIO", "PIRACAIA", ""
        ));

        mockMvc.perform(get("/api/admin/payments/pix-settings"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/payments/pix-settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payments/pix-settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_STUDENT"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payments/pix-settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pixKey").value("pix@mkstudio.com.br"));

        mockMvc.perform(put("/api/admin/payments/pix-settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pixKey\":\"x\",\"pixKeyType\":\"EMAIL\",\"recipientName\":\"MK\",\"city\":\"PIRACAIA\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/payments/{id}/pix", paymentId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/admin/payments/{id}/pix", paymentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/payments/{id}/pix", paymentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_STUDENT"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void remindersAndOptInEndpointsEnforceStrictRbac() throws Exception {
        UUID studentId = UUID.randomUUID();
        when(reminderService.listChurnRiskStudents(any())).thenReturn(List.of());
        when(reminderService.listDispatches(any(), any(), eq(0), eq(20)))
                .thenReturn(new PagedResponse<>(List.of(), 0, 20, 0, 0));
        when(reminderService.runReminders(true))
                .thenReturn(new ReminderRunSummaryResponse(true, LocalDate.now(), 1, 0, 0, 0, 0));

        // churn-risk allows ADMIN and INSTRUCTOR, denies STUDENT
        mockMvc.perform(get("/api/admin/reminders/churn-risk"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/reminders/churn-risk")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_STUDENT"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/reminders/churn-risk")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/reminders/churn-risk")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        // dispatches, run, and communications-opt-in are ADMIN-only
        mockMvc.perform(get("/api/admin/reminders/dispatches")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/reminders/dispatches")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/admin/reminders/run?dryRun=true")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/reminders/run?dryRun=true")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/admin/students/{id}/communications-opt-in", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"optIn\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void studentPortalOtpEndpointsAreRateLimited() throws Exception {
        when(studentPortalAuthService.requestOtp(any(), any(), any()))
                .thenReturn(new AuthMessageResponse("Se encontrarmos um cadastro ativo..."));
        when(studentPortalAuthService.verifyOtp(any(), any(), any()))
                .thenThrow(new BadCredentialsException("Código inválido."));

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/student/auth/request-otp")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.71");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"identifier\":\"11987654321\"}"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(post("/api/student/auth/request-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.71");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11987654321\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/student/auth/verify-otp")
                            .with(req -> {
                                req.setRemoteAddr("198.51.100.72");
                                return req;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"identifier\":\"11987654321\",\"code\":\"123456\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/student/auth/verify-otp")
                        .with(req -> {
                            req.setRemoteAddr("198.51.100.72");
                            return req;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"11987654321\",\"code\":\"123456\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
    }

    @Test
    void sessionCreditsRbacAllowsReadForInstructorAndRestrictsMutationsToAdmin() throws Exception {
        UUID studentId = UUID.randomUUID();
        UUID pkgId = UUID.randomUUID();
        StudentCreditsSummaryResponse summary = new StudentCreditsSummaryResponse(
                studentId, 8, 1, 9, 1, 12, List.of(), List.of()
        );
        SessionPackageResponse pkgResponse = new SessionPackageResponse(
                pkgId, studentId, "Pacote 8 aulas", 8, 8, 0, 96000, null,
                SessionPackageStatus.ACTIVE, null, "Admin", Instant.now()
        );

        when(sessionCreditService.getStudentCreditsSummary(studentId)).thenReturn(summary);
        when(sessionCreditService.createPackage(eq(studentId), any(), any())).thenReturn(pkgResponse);
        when(sessionCreditService.cancelPackage(eq(studentId), eq(pkgId), any())).thenReturn(pkgResponse);
        when(sessionCreditService.adjustMakeupCredits(eq(studentId), any(), any())).thenReturn(summary);

        mockMvc.perform(get("/api/admin/students/{id}/credits", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAvailableCredits").value(9));

        mockMvc.perform(get("/api/admin/students/{id}/credits", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/students/{id}/packages", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pacote 8\",\"totalCredits\":8}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/students/{id}/packages", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pacote 8\",\"totalCredits\":8}"))
                .andExpect(status().isCreated());

        mockMvc.perform(patch("/api/admin/students/{id}/packages/{pkgId}/cancel", studentId, pkgId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/admin/students/{id}/packages/{pkgId}/cancel", studentId, pkgId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/students/{id}/credits/adjust", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delta\":1,\"reason\":\"Ajuste\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/students/{id}/credits/adjust", studentId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"delta\":1,\"reason\":\"Ajuste\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void reportsEndpointsAreAdminOnly() throws Exception {
        ManagerialReportResponse report = new ManagerialReportResponse(
                "2026-07",
                "2026-12",
                6,
                Instant.now(),
                new ManagerialReportSummaryResponse(100000, 75000, 25000, 10000, 75.0, 10.0, 5, 2, 1, 90.0, 10, 8, 80.0, "Segunda", "08:00–09:00"),
                List.of(),
                0,
                List.of()
        );
        when(managerialReportService.buildReport(any(), any(), any())).thenReturn(report);
        when(managerialReportExportService.toCsv(report)).thenReturn("csv".getBytes());
        when(managerialReportExportService.toPdf(report)).thenReturn("%PDF-1.4".getBytes());

        mockMvc.perform(get("/api/admin/reports/overview"))
                .andExpect(status().isUnauthorized());

        for (String endpoint : List.of("/api/admin/reports/overview", "/api/admin/reports/export.csv", "/api/admin/reports/export.pdf")) {
            mockMvc.perform(get(endpoint)
                            .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                    .andExpect(status().isForbidden());

            mockMvc.perform(get(endpoint)
                            .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void payoutsEndpointsAreAdminOnly() throws Exception {
        UUID instId = UUID.randomUUID();
        UUID closingId = UUID.randomUUID();
        InstructorPayoutSummaryResponse summary = new InstructorPayoutSummaryResponse(
                instId, "Camila", "camila@mkstudio.local", UserRole.INSTRUCTOR, true,
                PayoutModel.FIXED_PER_SESSION, 6000, null, 2, 1, 0, 12000, null, List.of()
        );
        MonthlyPayoutOverviewResponse overview = new MonthlyPayoutOverviewResponse(
                "2026-12", 2, 12000, 0, 0, List.of(summary)
        );
        PayoutClosingResponse closing = new PayoutClosingResponse(
                closingId, instId, "Camila", "2026-12", PayoutModel.FIXED_PER_SESSION, 6000, null,
                2, 0, 12000, PayoutClosingStatus.CLOSED, null, "Admin", "admin@mkstudio.local",
                Instant.now(), null, null
        );
        when(instructorPayoutService.getMonthlyOverview(any())).thenReturn(overview);
        when(instructorPayoutService.getInstructorMonthlyStatement(eq(instId), any())).thenReturn(summary);
        when(instructorPayoutService.updatePayoutRule(eq(instId), any())).thenReturn(
                new UserSummaryResponse(instId, "Camila", "camila@mkstudio.local", UserRole.INSTRUCTOR, true, Instant.now())
        );
        when(instructorPayoutService.closeMonth(any(), any())).thenReturn(closing);
        when(instructorPayoutService.markPaid(eq(closingId), any())).thenReturn(closing);
        when(instructorPayoutExportService.toCsv(any(), any())).thenReturn("csv".getBytes());
        when(instructorPayoutExportService.toPdf(any(), any())).thenReturn("%PDF".getBytes());

        mockMvc.perform(get("/api/admin/payouts/monthly"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/admin/payouts/monthly")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/payouts/monthly")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/admin/payouts/instructors/{id}/rule", instId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payoutModel\":\"FIXED_PER_SESSION\",\"payoutFixedCents\":6000}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/payouts/instructors/{id}/rule", instId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payoutModel\":\"FIXED_PER_SESSION\",\"payoutFixedCents\":6000}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/payouts/closings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instructorId\":\"%s\",\"referenceMonth\":\"2026-12\"}".formatted(instId)))
                .andExpect(status().isCreated());

        mockMvc.perform(patch("/api/admin/payouts/closings/{id}/pay", closingId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/admin/payouts/closings/{id}", closingId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/admin/payouts/instructors/{id}/export.csv", instId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/payouts/instructors/{id}/export.pdf", instId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void studioSettingsEndpointsAreAdminOnly() throws Exception {
        UUID planId = UUID.randomUUID();
        StudioSettingsResponse settings = new StudioSettingsResponse(
                "MK Studio",
                java.time.LocalTime.of(6, 0),
                java.time.LocalTime.of(21, 0),
                60,
                List.of(java.time.DayOfWeek.MONDAY),
                12,
                60,
                "America/Sao_Paulo",
                Instant.now()
        );
        PlanTemplateResponse plan = new PlanTemplateResponse(
                planId, "Plano 2x", 32000, 10, 2, null, true, 0, Instant.now()
        );
        when(studioSettingsService.getSettings()).thenReturn(settings);
        when(studioSettingsService.updateSettings(any())).thenReturn(settings);
        when(studioSettingsService.listPlanTemplates(false)).thenReturn(List.of(plan));
        when(studioSettingsService.createPlanTemplate(any())).thenReturn(plan);
        when(studioSettingsService.updatePlanTemplate(eq(planId), any())).thenReturn(plan);

        mockMvc.perform(get("/api/admin/settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR"))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/admin/settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studioName": "MK Studio",
                                  "openingTime": "06:00",
                                  "closingTime": "21:00",
                                  "defaultSessionDurationMinutes": 60,
                                  "operatingDays": ["MONDAY"],
                                  "cancellationNoticeHours": 12,
                                  "reassessmentDueDays": 60
                                }
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/admin/settings")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "studioName": "MK Studio",
                                  "openingTime": "06:00",
                                  "closingTime": "21:00",
                                  "defaultSessionDurationMinutes": 60,
                                  "operatingDays": ["MONDAY"],
                                  "cancellationNoticeHours": 12,
                                  "reassessmentDueDays": 60
                                }
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/settings/plans")
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Plano 2x\",\"monthlyFeeCents\":32000,\"defaultDueDay\":10}"))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/admin/settings/plans/{id}", planId)
                        .with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_ADMIN"))))
                .andExpect(status().isNoContent());
    }

    private String mintSignedJwt(String scope) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mk-studio-api")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .subject(UUID.randomUUID().toString())
                .claim("email", "admin@mkstudio.local")
                .claim("name", "Admin")
                .claim("scope", scope)
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static AuthSessionResult stubSessionResult() {
        return new AuthSessionResult(stubLoginResponse(), "fake-refresh-token");
    }

    private static LoginResponse stubLoginResponse() {
        return new LoginResponse(
                "fake-token",
                "Bearer",
                900,
                new LoginResponse.AuthenticatedUser(UUID.randomUUID(), "Admin", "admin@mkstudio.local", "ADMIN")
        );
    }
}
