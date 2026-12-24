package com.mkstudio.portal;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.auth.AuthMessageResponse;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.portal.dto.StudentLoginResponse;
import com.mkstudio.portal.dto.StudentOtpRequest;
import com.mkstudio.portal.dto.StudentPortalProfile;
import com.mkstudio.portal.dto.StudentSessionResult;
import com.mkstudio.portal.dto.StudentVerifyMagicLinkRequest;
import com.mkstudio.portal.dto.StudentVerifyOtpRequest;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentPortalAuthService {

    private static final Logger log = LoggerFactory.getLogger(StudentPortalAuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String NEUTRAL_OTP_MESSAGE =
            "Se encontrarmos um cadastro ativo com esse contato, enviaremos um código e um link de acesso.";
    private static final String INVALID_OTP_MESSAGE =
            "Código inválido ou expirado. Solicite um novo código.";
    private static final String INVALID_MAGIC_LINK_MESSAGE =
            "Link de acesso inválido ou expirado. Solicite um novo link.";

    private final StudentRepository studentRepository;
    private final StudentAuthChallengeRepository challengeRepository;
    private final StudentRefreshTokenRepository refreshTokenRepository;
    private final StudentPortalAuthNotifier notifier;
    private final StudentPortalPrincipalResolver principalResolver;
    private final AuditLogService auditLogService;
    private final JwtEncoder jwtEncoder;
    private final long otpExpirationMinutes;
    private final int maxOtpAttempts;
    private final long jwtExpirationSeconds;
    private final long refreshTokenExpirationSeconds;
    private final String frontendBaseUrl;

    public StudentPortalAuthService(
            StudentRepository studentRepository,
            StudentAuthChallengeRepository challengeRepository,
            StudentRefreshTokenRepository refreshTokenRepository,
            StudentPortalAuthNotifier notifier,
            StudentPortalPrincipalResolver principalResolver,
            AuditLogService auditLogService,
            JwtEncoder jwtEncoder,
            @Value("${app.security.student-portal.otp-expiration-minutes:10}") long otpExpirationMinutes,
            @Value("${app.security.student-portal.max-otp-attempts:5}") int maxOtpAttempts,
            @Value("${app.security.student-portal.jwt-expiration-seconds:900}") long jwtExpirationSeconds,
            @Value("${app.security.student-portal.refresh-token-expiration-seconds:1209600}") long refreshTokenExpirationSeconds,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl
    ) {
        this.studentRepository = studentRepository;
        this.challengeRepository = challengeRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.notifier = notifier;
        this.principalResolver = principalResolver;
        this.auditLogService = auditLogService;
        this.jwtEncoder = jwtEncoder;
        this.otpExpirationMinutes = Math.max(1L, otpExpirationMinutes);
        this.maxOtpAttempts = Math.max(1, maxOtpAttempts);
        this.jwtExpirationSeconds = Math.max(60L, jwtExpirationSeconds);
        this.refreshTokenExpirationSeconds = Math.max(60L, refreshTokenExpirationSeconds);
        this.frontendBaseUrl = normalizeBaseUrl(frontendBaseUrl);
    }

    @Transactional
    public AuthMessageResponse requestOtp(StudentOtpRequest request, String ip, String userAgent) {
        Optional<Student> studentOpt = resolveEligibleStudentByIdentifier(request.identifier());
        if (studentOpt.isEmpty()) {
            return new AuthMessageResponse(NEUTRAL_OTP_MESSAGE);
        }

        Student student = studentOpt.get();
        StudentAuthChannel channel = resolveChannel(request.identifier(), request.channel(), student);
        Instant now = Instant.now();

        challengeRepository.markAllUnconsumedByStudentId(student.getId(), now);

        UUID challengeId = UUID.randomUUID();
        String otpCode = generateOtpCode();
        String rawMagicToken = generateSecureToken();

        StudentAuthChallenge challenge = new StudentAuthChallenge();
        challenge.setId(challengeId);
        challenge.setStudent(student);
        challenge.setChannel(channel);
        challenge.setOtpHash(sha256Hex(challengeId + ":" + otpCode));
        challenge.setMagicTokenHash(sha256Hex(rawMagicToken));
        challenge.setFailedAttempts((short) 0);
        challenge.setExpiresAt(now.plusSeconds(otpExpirationMinutes * 60L));
        challengeRepository.save(challenge);

        String magicLinkUrl = frontendBaseUrl + "/aluno/acesso?token=" + rawMagicToken;
        notifier.sendAccessCode(student, channel, otpCode, magicLinkUrl, otpExpirationMinutes);

        String contact = channel == StudentAuthChannel.EMAIL ? student.getEmail() : student.getPhone();
        auditLogService.record(
                AuditAction.STUDENT_PORTAL_OTP_REQUESTED,
                student.getId(),
                null,
                AuditActor.student(contact, student.getFullName(), ip, userAgent),
                "Canal: " + channel.name()
        );

        return new AuthMessageResponse(NEUTRAL_OTP_MESSAGE);
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public StudentSessionResult verifyOtp(StudentVerifyOtpRequest request, String ip, String userAgent) {
        Optional<Student> studentOpt = resolveEligibleStudentByIdentifier(request.identifier());
        if (studentOpt.isEmpty()) {
            throw new BadCredentialsException(INVALID_OTP_MESSAGE);
        }

        Student student = studentOpt.get();
        Instant now = Instant.now();
        Optional<StudentAuthChallenge> challengeOpt = challengeRepository
                .findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(student.getId());

        if (challengeOpt.isEmpty()) {
            recordLoginFailed(student, null, "OTP ausente ou já utilizado", ip, userAgent);
            throw new BadCredentialsException(INVALID_OTP_MESSAGE);
        }

        StudentAuthChallenge challenge = challengeOpt.get();
        String contact = contactForChannel(student, challenge.getChannel());

        if (challenge.getExpiresAt().isBefore(now)) {
            challenge.setConsumedAt(now);
            challengeRepository.save(challenge);
            recordLoginFailed(student, contact, "OTP expirado (" + challenge.getChannel() + ")", ip, userAgent);
            throw new BadCredentialsException(INVALID_OTP_MESSAGE);
        }

        String submittedHash = sha256Hex(challenge.getId() + ":" + request.code().trim());
        boolean matched = MessageDigest.isEqual(
                submittedHash.getBytes(StandardCharsets.UTF_8),
                challenge.getOtpHash().getBytes(StandardCharsets.UTF_8)
        );

        if (!matched) {
            int attempts = challenge.getFailedAttempts() + 1;
            challenge.setFailedAttempts((short) attempts);
            String reason = "OTP incorreto (" + challenge.getChannel() + ", tentativa " + attempts + ")";
            if (attempts >= maxOtpAttempts) {
                challenge.setConsumedAt(now);
                reason = "OTP bloqueado por excesso de tentativas (" + challenge.getChannel() + ")";
            }
            challengeRepository.save(challenge);
            recordLoginFailed(student, contact, reason, ip, userAgent);
            throw new BadCredentialsException(INVALID_OTP_MESSAGE);
        }

        challenge.setConsumedAt(now);
        challengeRepository.save(challenge);
        challengeRepository.markAllUnconsumedByStudentId(student.getId(), now);

        auditLogService.record(
                AuditAction.STUDENT_PORTAL_LOGIN_SUCCEEDED,
                student.getId(),
                null,
                AuditActor.student(contact, student.getFullName(), ip, userAgent),
                "Método: OTP (" + challenge.getChannel() + ")"
        );

        return issueSessionForStudent(student, UUID.randomUUID(), now).session();
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public StudentSessionResult verifyMagicLink(
            StudentVerifyMagicLinkRequest request,
            String ip,
            String userAgent
    ) {
        String rawToken = NormalizationUtils.trimToNull(request.token());
        if (rawToken == null) {
            throw new BadCredentialsException(INVALID_MAGIC_LINK_MESSAGE);
        }

        StudentAuthChallenge challenge = challengeRepository.findByMagicTokenHash(sha256Hex(rawToken))
                .orElseThrow(() -> new BadCredentialsException(INVALID_MAGIC_LINK_MESSAGE));

        Student student = challenge.getStudent();
        String contact = contactForChannel(student, challenge.getChannel());
        Instant now = Instant.now();

        if (challenge.getConsumedAt() != null || challenge.getExpiresAt().isBefore(now)) {
            if (challenge.getConsumedAt() == null) {
                challenge.setConsumedAt(now);
                challengeRepository.save(challenge);
            }
            recordLoginFailed(student, contact, "Link mágico inválido ou expirado (" + challenge.getChannel() + ")", ip, userAgent);
            throw new BadCredentialsException(INVALID_MAGIC_LINK_MESSAGE);
        }

        if (student.getStatus() == StudentStatus.INACTIVE) {
            challenge.setConsumedAt(now);
            challengeRepository.save(challenge);
            recordLoginFailed(student, contact, "Tentativa de acesso em cadastro inativo", ip, userAgent);
            throw new BadCredentialsException("Cadastro inativo. Entre em contato com o estúdio.");
        }

        challenge.setConsumedAt(now);
        challengeRepository.save(challenge);
        challengeRepository.markAllUnconsumedByStudentId(student.getId(), now);

        auditLogService.record(
                AuditAction.STUDENT_PORTAL_LOGIN_SUCCEEDED,
                student.getId(),
                null,
                AuditActor.student(contact, student.getFullName(), ip, userAgent),
                "Método: MAGIC_LINK (" + challenge.getChannel() + ")"
        );

        return issueSessionForStudent(student, UUID.randomUUID(), now).session();
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public StudentSessionResult refreshSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Sessão expirada. Entre novamente.");
        }

        StudentRefreshToken stored = refreshTokenRepository.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
                .orElseThrow(() -> new BadCredentialsException("Sessão expirada. Entre novamente."));

        Instant now = Instant.now();
        if (stored.getRevokedAt() != null) {
            log.warn(
                    "Tentativa de reutilização de refresh token revogado no Portal do Aluno: studentId={}, familyId={}",
                    stored.getStudent().getId(),
                    stored.getFamilyId()
            );
            refreshTokenRepository.revokeAllActiveByFamilyId(stored.getFamilyId(), now);
            throw new BadCredentialsException("Sessão invalidada por segurança. Entre novamente.");
        }

        if (stored.getExpiresAt().isBefore(now)) {
            stored.setRevokedAt(now);
            refreshTokenRepository.save(stored);
            throw new BadCredentialsException("Sessão expirada. Entre novamente.");
        }

        Student student = stored.getStudent();
        if (student.getStatus() == StudentStatus.INACTIVE) {
            refreshTokenRepository.revokeAllActiveByStudentId(student.getId(), now);
            throw new BadCredentialsException("Cadastro inativo. Entre em contato com o estúdio.");
        }

        IssuedSession issued = issueSessionForStudent(student, stored.getFamilyId(), now);
        stored.setRevokedAt(now);
        stored.setReplacedByTokenId(issued.refreshTokenEntity().getId());
        refreshTokenRepository.save(stored);

        return issued.session();
    }

    @Transactional
    public void logoutSession(String rawRefreshToken, String ip, String userAgent) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
                .ifPresent(token -> {
                    Instant now = Instant.now();
                    if (token.getRevokedAt() == null) {
                        token.setRevokedAt(now);
                        refreshTokenRepository.save(token);
                    }
                    Student student = token.getStudent();
                    String contact = student.getEmail() != null ? student.getEmail() : student.getPhone();
                    auditLogService.record(
                            AuditAction.STUDENT_PORTAL_LOGOUT,
                            student.getId(),
                            null,
                            AuditActor.student(contact, student.getFullName(), ip, userAgent),
                            "Logout no Portal do Aluno"
                    );
                });
    }

    @Transactional(readOnly = true)
    public StudentPortalProfile getCurrentStudent(Authentication authentication) {
        Student student = principalResolver.resolveActiveStudent(authentication);
        return StudentPortalProfile.from(student);
    }

    private IssuedSession issueSessionForStudent(Student student, UUID familyId, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mk-studio-api")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(jwtExpirationSeconds))
                .subject(student.getId().toString())
                .claim("studentId", student.getId().toString())
                .claim("name", student.getFullName())
                .claim("scope", "STUDENT")
                .build();

        JwsHeader jwsHeader = JwsHeader.with(MacAlgorithm.HS256).build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, claims)).getTokenValue();

        String rawRefreshToken = generateSecureToken();
        StudentRefreshToken refreshToken = new StudentRefreshToken();
        refreshToken.setId(UUID.randomUUID());
        refreshToken.setStudent(student);
        refreshToken.setFamilyId(familyId);
        refreshToken.setTokenHash(sha256Hex(rawRefreshToken));
        refreshToken.setExpiresAt(now.plusSeconds(refreshTokenExpirationSeconds));
        refreshTokenRepository.save(refreshToken);

        StudentLoginResponse response = new StudentLoginResponse(
                accessToken,
                "Bearer",
                jwtExpirationSeconds,
                StudentPortalProfile.from(student)
        );
        return new IssuedSession(new StudentSessionResult(response, rawRefreshToken), refreshToken);
    }

    private Optional<Student> resolveEligibleStudentByIdentifier(String rawIdentifier) {
        String trimmed = NormalizationUtils.trimToNull(rawIdentifier);
        if (trimmed == null) {
            return Optional.empty();
        }

        if (trimmed.contains("@")) {
            String normalizedEmail = NormalizationUtils.normalizeEmail(trimmed);
            List<Student> matches = studentRepository.findAllByEmailIgnoreCaseOrderByCreatedAtDesc(normalizedEmail)
                    .stream()
                    .filter(s -> s.getStatus() != StudentStatus.INACTIVE)
                    .toList();
            if (matches.size() == 1) {
                return Optional.of(matches.get(0));
            }
            if (matches.size() > 1) {
                log.warn(
                        "Múltiplos alunos ativos compartilham o mesmo e-mail no login do Portal do Aluno; solicitação ignorada por ambiguidade."
                );
            }
            return Optional.empty();
        }

        String normalizedPhone = normalizePhone(trimmed);
        if (normalizedPhone == null) {
            return Optional.empty();
        }
        return studentRepository.findByPhone(normalizedPhone)
                .filter(s -> s.getStatus() != StudentStatus.INACTIVE);
    }

    private StudentAuthChannel resolveChannel(
            String rawIdentifier,
            StudentAuthChannel requestedChannel,
            Student student
    ) {
        boolean hasEmail = student.getEmail() != null && !student.getEmail().isBlank();
        if (requestedChannel == StudentAuthChannel.EMAIL && hasEmail) {
            return StudentAuthChannel.EMAIL;
        }
        if (requestedChannel == StudentAuthChannel.WHATSAPP) {
            return StudentAuthChannel.WHATSAPP;
        }
        if (rawIdentifier != null && rawIdentifier.contains("@") && hasEmail) {
            return StudentAuthChannel.EMAIL;
        }
        return StudentAuthChannel.WHATSAPP;
    }

    private void recordLoginFailed(
            Student student,
            String contact,
            String details,
            String ip,
            String userAgent
    ) {
        String actorContact = contact != null ? contact : (student.getEmail() != null ? student.getEmail() : student.getPhone());
        auditLogService.record(
                AuditAction.STUDENT_PORTAL_LOGIN_FAILED,
                student.getId(),
                null,
                AuditActor.student(actorContact, student.getFullName(), ip, userAgent),
                details
        );
    }

    private static String contactForChannel(Student student, StudentAuthChannel channel) {
        return channel == StudentAuthChannel.EMAIL ? student.getEmail() : student.getPhone();
    }

    static String normalizePhone(String rawPhone) {
        String digits = NormalizationUtils.digitsOnly(rawPhone);
        if (digits == null) {
            return null;
        }
        if ((digits.length() == 12 || digits.length() == 13) && digits.startsWith("55")) {
            digits = digits.substring(2);
        }
        if (digits.length() == 10 || digits.length() == 11) {
            return digits;
        }
        return null;
    }

    public static String sha256Hex(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível.", ex);
        }
    }

    private static String generateOtpCode() {
        return String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
    }

    private static String generateSecureToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeBaseUrl(String raw) {
        String trimmed = raw == null ? "http://localhost:5173" : raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? "http://localhost:5173" : trimmed;
    }

    private record IssuedSession(StudentSessionResult session, StudentRefreshToken refreshTokenEntity) {
    }
}
