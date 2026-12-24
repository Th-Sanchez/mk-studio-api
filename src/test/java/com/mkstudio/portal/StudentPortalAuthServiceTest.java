package com.mkstudio.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.auth.AuthMessageResponse;
import com.mkstudio.portal.dto.StudentOtpRequest;
import com.mkstudio.portal.dto.StudentSessionResult;
import com.mkstudio.portal.dto.StudentVerifyMagicLinkRequest;
import com.mkstudio.portal.dto.StudentVerifyOtpRequest;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class StudentPortalAuthServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private StudentAuthChallengeRepository challengeRepository;

    @Mock
    private StudentRefreshTokenRepository refreshTokenRepository;

    @Mock
    private StudentPortalAuthNotifier notifier;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private JwtEncoder jwtEncoder;

    private StudentPortalPrincipalResolver principalResolver;
    private StudentPortalAuthService service;

    @BeforeEach
    void setUp() {
        principalResolver = new StudentPortalPrincipalResolver(studentRepository);
        service = new StudentPortalAuthService(
                studentRepository,
                challengeRepository,
                refreshTokenRepository,
                notifier,
                principalResolver,
                auditLogService,
                jwtEncoder,
                10L,
                3,
                900L,
                1209600L,
                "https://mkstudio.local/"
        );

        Jwt stubJwt = Jwt.withTokenValue("stub-student-jwt")
                .header("alg", "HS256")
                .subject(UUID.randomUUID().toString())
                .claim("scope", "STUDENT")
                .build();
        lenient().when(jwtEncoder.encode(any(JwtEncoderParameters.class))).thenReturn(stubJwt);
    }

    @Test
    void requestOtpReturnsNeutralMessageForUnknownInactiveAndAmbiguousEmail() {
        when(studentRepository.findByPhone("11999990000")).thenReturn(Optional.empty());
        AuthMessageResponse unknownResp = service.requestOtp(
                new StudentOtpRequest("(11) 99999-0000", StudentAuthChannel.WHATSAPP),
                "127.0.0.1",
                "JUnit"
        );
        assertThat(unknownResp.message()).contains("Se encontrarmos um cadastro ativo");

        Student inactive = student(UUID.randomUUID(), "Inativo", "11988887777", "inativo@exemplo.com", StudentStatus.INACTIVE);
        when(studentRepository.findByPhone("11988887777")).thenReturn(Optional.of(inactive));
        AuthMessageResponse inactiveResp = service.requestOtp(
                new StudentOtpRequest("5511988887777", null),
                "127.0.0.1",
                "JUnit"
        );
        assertThat(inactiveResp.message()).isEqualTo(unknownResp.message());

        Student a = student(UUID.randomUUID(), "Aluno A", "11911112222", "dup@exemplo.com", StudentStatus.ACTIVE);
        Student b = student(UUID.randomUUID(), "Aluno B", "11933334444", "dup@exemplo.com", StudentStatus.ACTIVE);
        when(studentRepository.findAllByEmailIgnoreCaseOrderByCreatedAtDesc("dup@exemplo.com"))
                .thenReturn(List.of(a, b));
        AuthMessageResponse dupResp = service.requestOtp(
                new StudentOtpRequest("dup@exemplo.com", StudentAuthChannel.EMAIL),
                "127.0.0.1",
                "JUnit"
        );
        assertThat(dupResp.message()).isEqualTo(unknownResp.message());

        verify(notifier, never()).sendAccessCode(any(), any(), any(), any(), anyLong());
        verify(challengeRepository, never()).save(any());
    }

    @Test
    void requestOtpAndVerifyOtpByWhatsAppSucceedsAndConsumesChallenge() {
        Student student = student(UUID.randomUUID(), "Maria Silva", "11987654321", "maria@exemplo.com", StudentStatus.ACTIVE);
        when(studentRepository.findByPhone("11987654321")).thenReturn(Optional.of(student));

        service.requestOtp(new StudentOtpRequest("(11) 98765-4321", null), "198.51.100.5", "Mozilla");

        ArgumentCaptor<StudentAuthChallenge> challengeCaptor = ArgumentCaptor.forClass(StudentAuthChallenge.class);
        ArgumentCaptor<String> otpCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> linkCaptor = ArgumentCaptor.forClass(String.class);
        verify(challengeRepository).markAllUnconsumedByStudentId(eq(student.getId()), any(Instant.class));
        verify(challengeRepository).save(challengeCaptor.capture());
        verify(notifier).sendAccessCode(
                eq(student),
                eq(StudentAuthChannel.WHATSAPP),
                otpCaptor.capture(),
                linkCaptor.capture(),
                eq(10L)
        );
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_PORTAL_OTP_REQUESTED),
                eq(student.getId()),
                isNull(),
                any(),
                eq("Canal: WHATSAPP")
        );

        String otp = otpCaptor.getValue();
        assertThat(otp).matches("^\\d{6}$");
        assertThat(linkCaptor.getValue()).startsWith("https://mkstudio.local/aluno/acesso?token=");

        StudentAuthChallenge saved = challengeCaptor.getValue();
        assertThat(saved.getOtpHash()).isEqualTo(StudentPortalAuthService.sha256Hex(saved.getId() + ":" + otp));
        when(challengeRepository.findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(student.getId()))
                .thenReturn(Optional.of(saved));

        StudentSessionResult session = service.verifyOtp(
                new StudentVerifyOtpRequest("5511987654321", otp),
                "198.51.100.5",
                "Mozilla"
        );

        assertThat(session.response().accessToken()).isEqualTo("stub-student-jwt");
        assertThat(session.response().student().studentId()).isEqualTo(student.getId());
        assertThat(session.response().student().role()).isEqualTo("STUDENT");
        assertThat(session.refreshToken()).isNotBlank();
        assertThat(saved.getConsumedAt()).isNotNull();
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_PORTAL_LOGIN_SUCCEEDED),
                eq(student.getId()),
                isNull(),
                any(),
                eq("Método: OTP (WHATSAPP)")
        );
    }

    @Test
    void verifyOtpLocksChallengeAfterMaxFailedAttemptsAndAuditsWithoutLeakingCode() {
        Student student = student(UUID.randomUUID(), "João Souza", "11912345678", "joao@exemplo.com", StudentStatus.ACTIVE);
        StudentAuthChallenge challenge = new StudentAuthChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setStudent(student);
        challenge.setChannel(StudentAuthChannel.EMAIL);
        challenge.setOtpHash(StudentPortalAuthService.sha256Hex(challenge.getId() + ":654321"));
        challenge.setMagicTokenHash("magic-hash");
        challenge.setExpiresAt(Instant.now().plusSeconds(300));

        when(studentRepository.findAllByEmailIgnoreCaseOrderByCreatedAtDesc("joao@exemplo.com"))
                .thenReturn(List.of(student));
        when(challengeRepository.findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(student.getId()))
                .thenReturn(Optional.of(challenge));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.verifyOtp(
                    new StudentVerifyOtpRequest("joao@exemplo.com", "000000"),
                    "198.51.100.7",
                    "JUnit"
            )).isInstanceOf(BadCredentialsException.class);
        }

        assertThat(challenge.getFailedAttempts()).isEqualTo((short) 3);
        assertThat(challenge.getConsumedAt()).isNotNull();
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_PORTAL_LOGIN_FAILED),
                eq(student.getId()),
                isNull(),
                any(),
                contains("bloqueado por excesso de tentativas")
        );
    }

    @Test
    void verifyMagicLinkSucceedsOnceAndRejectsExpiredOrConsumed() {
        Student student = student(UUID.randomUUID(), "Ana Costa", "11955556666", "ana@exemplo.com", StudentStatus.ACTIVE);
        String rawToken = "secure-magic-token-123";
        StudentAuthChallenge challenge = new StudentAuthChallenge();
        challenge.setId(UUID.randomUUID());
        challenge.setStudent(student);
        challenge.setChannel(StudentAuthChannel.EMAIL);
        challenge.setOtpHash("otp-hash");
        challenge.setMagicTokenHash(StudentPortalAuthService.sha256Hex(rawToken));
        challenge.setExpiresAt(Instant.now().plusSeconds(300));

        when(challengeRepository.findByMagicTokenHash(StudentPortalAuthService.sha256Hex(rawToken)))
                .thenReturn(Optional.of(challenge));

        StudentSessionResult result = service.verifyMagicLink(
                new StudentVerifyMagicLinkRequest(rawToken),
                "198.51.100.8",
                "JUnit"
        );
        assertThat(result.response().student().studentId()).isEqualTo(student.getId());
        assertThat(challenge.getConsumedAt()).isNotNull();

        assertThatThrownBy(() -> service.verifyMagicLink(
                new StudentVerifyMagicLinkRequest(rawToken),
                "198.51.100.8",
                "JUnit"
        )).isInstanceOf(BadCredentialsException.class);

        StudentAuthChallenge expired = new StudentAuthChallenge();
        expired.setId(UUID.randomUUID());
        expired.setStudent(student);
        expired.setChannel(StudentAuthChannel.WHATSAPP);
        expired.setOtpHash("otp-hash-2");
        expired.setMagicTokenHash(StudentPortalAuthService.sha256Hex("expired-token"));
        expired.setExpiresAt(Instant.now().minusSeconds(60));
        when(challengeRepository.findByMagicTokenHash(StudentPortalAuthService.sha256Hex("expired-token")))
                .thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.verifyMagicLink(
                new StudentVerifyMagicLinkRequest("expired-token"),
                "198.51.100.8",
                "JUnit"
        )).isInstanceOf(BadCredentialsException.class);
        assertThat(expired.getConsumedAt()).isNotNull();
    }

    @Test
    void refreshSessionRotatesTokenAndRevokesWholeFamilyOnReuse() {
        Student student = student(UUID.randomUUID(), "Lucas Dias", "11944445555", "lucas@exemplo.com", StudentStatus.ACTIVE);
        UUID familyId = UUID.randomUUID();

        StudentRefreshToken active = new StudentRefreshToken();
        active.setId(UUID.randomUUID());
        active.setStudent(student);
        active.setFamilyId(familyId);
        active.setTokenHash(StudentPortalAuthService.sha256Hex("refresh-v1"));
        active.setExpiresAt(Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(active.getTokenHash())).thenReturn(Optional.of(active));

        StudentSessionResult rotated = service.refreshSession("refresh-v1");
        assertThat(rotated.refreshToken()).isNotBlank();
        assertThat(active.getRevokedAt()).isNotNull();
        assertThat(active.getReplacedByTokenId()).isNotNull();

        assertThatThrownBy(() -> service.refreshSession("refresh-v1"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("invalidada por segurança");
        verify(refreshTokenRepository).revokeAllActiveByFamilyId(eq(familyId), any(Instant.class));
    }

    @Test
    void principalResolverEnforcesStudentScopeAndMatchingSubject() {
        UUID studentId = UUID.randomUUID();

        Jwt adminJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(studentId.toString())
                .claim("studentId", studentId.toString())
                .claim("scope", "ADMIN")
                .build();
        assertThatThrownBy(() -> principalResolver.resolveStudentId(
                new JwtAuthenticationToken(adminJwt, List.of(new SimpleGrantedAuthority("SCOPE_ADMIN")))
        )).isInstanceOf(AccessDeniedException.class);

        Jwt instructorJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(studentId.toString())
                .claim("scope", "INSTRUCTOR")
                .build();
        assertThatThrownBy(() -> principalResolver.resolveStudentId(
                new JwtAuthenticationToken(instructorJwt, List.of(new SimpleGrantedAuthority("SCOPE_INSTRUCTOR")))
        )).isInstanceOf(AccessDeniedException.class);

        Jwt mismatchedJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(studentId.toString())
                .claim("studentId", UUID.randomUUID().toString())
                .claim("scope", "STUDENT")
                .build();
        assertThatThrownBy(() -> principalResolver.resolveStudentId(
                new JwtAuthenticationToken(mismatchedJwt, List.of(new SimpleGrantedAuthority("SCOPE_STUDENT")))
        )).isInstanceOf(AccessDeniedException.class);

        Jwt missingIdJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .claim("scope", "STUDENT")
                .build();
        assertThatThrownBy(() -> principalResolver.resolveStudentId(
                new JwtAuthenticationToken(missingIdJwt, List.of(new SimpleGrantedAuthority("SCOPE_STUDENT")))
        )).isInstanceOf(AccessDeniedException.class);

        Jwt validJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(studentId.toString())
                .claim("studentId", studentId.toString())
                .claim("scope", "STUDENT")
                .build();
        assertThat(principalResolver.resolveStudentId(
                new JwtAuthenticationToken(validJwt, List.of(new SimpleGrantedAuthority("SCOPE_STUDENT")))
        )).isEqualTo(studentId);
    }

    private static Student student(UUID id, String name, String phone, String email, StudentStatus status) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(name);
        student.setPhone(phone);
        student.setEmail(email);
        student.setStatus(status);
        return student;
    }
}
