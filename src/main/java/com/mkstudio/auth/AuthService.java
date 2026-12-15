package com.mkstudio.auth;

import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Pattern HAS_LETTER = Pattern.compile(".*[A-Za-z].*");
    private static final Pattern HAS_DIGIT = Pattern.compile(".*\\d.*");
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final PasswordResetNotifier passwordResetNotifier;
    private final long jwtExpirationSeconds;
    private final long refreshTokenExpirationSeconds;
    private final long passwordResetExpirationMinutes;
    private final String frontendBaseUrl;
    private final int maxFailedLoginAttempts;
    private final long loginLockoutDurationMinutes;

    public AuthService(
            UserRepository userRepository,
            PasswordResetTokenRepository tokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtEncoder jwtEncoder,
            PasswordResetNotifier passwordResetNotifier,
            @Value("${app.security.jwt-expiration-seconds}") long jwtExpirationSeconds,
            @Value("${app.security.refresh-token-expiration-seconds:604800}") long refreshTokenExpirationSeconds,
            @Value("${app.security.password-reset-expiration-minutes:30}") long passwordResetExpirationMinutes,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl,
            @Value("${app.security.login-lockout.max-failed-attempts:5}") int maxFailedLoginAttempts,
            @Value("${app.security.login-lockout.duration-minutes:15}") long loginLockoutDurationMinutes
    ) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.passwordResetNotifier = passwordResetNotifier;
        this.jwtExpirationSeconds = jwtExpirationSeconds;
        this.refreshTokenExpirationSeconds = Math.max(60L, refreshTokenExpirationSeconds);
        this.passwordResetExpirationMinutes = passwordResetExpirationMinutes;
        this.frontendBaseUrl = normalizeBaseUrl(frontendBaseUrl);
        this.maxFailedLoginAttempts = Math.max(1, maxFailedLoginAttempts);
        this.loginLockoutDurationMinutes = Math.max(1L, loginLockoutDurationMinutes);
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, AccountLockedException.class})
    public LoginResponse login(LoginRequest request) {
        return loginWithSession(request).response();
    }

    @Transactional(noRollbackFor = {BadCredentialsException.class, AccountLockedException.class})
    public AuthSessionResult loginWithSession(LoginRequest request) {
        String email = NormalizationUtils.normalizeEmail(request.email());
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BadCredentialsException("E-mail ou senha inválidos."));

        Instant now = Instant.now();
        if (!user.isActive()) {
            log.warn("Tentativa de login em conta desativada: email={}", user.getEmail());
            throw new BadCredentialsException("Conta desativada. Entre em contato com o administrador.");
        }

        if (user.isLockedAt(now)) {
            long retryAfterSeconds = Math.max(1L, (Duration.between(now, user.getLockedUntil()).toMillis() + 999L) / 1000L);
            log.warn(
                    "Tentativa de login em conta temporariamente bloqueada: email={}, retryAfterSeconds={}",
                    user.getEmail(),
                    retryAfterSeconds
            );
            throw new AccountLockedException(buildLockoutMessage(retryAfterSeconds), retryAfterSeconds);
        }

        boolean lockoutCleared = false;
        if (user.getLockedUntil() != null) {
            user.resetLoginLockout();
            lockoutCleared = true;
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts((short) attempts);

            if (attempts >= maxFailedLoginAttempts) {
                long lockSeconds = loginLockoutDurationMinutes * 60L;
                Instant lockedUntil = now.plusSeconds(lockSeconds);
                user.setLockedUntil(lockedUntil);
                userRepository.save(user);
                log.warn(
                        "Conta bloqueada temporariamente após {} falhas consecutivas de login: email={}, lockedUntil={}",
                        attempts,
                        user.getEmail(),
                        lockedUntil
                );
                throw new AccountLockedException(buildLockoutMessage(lockSeconds), lockSeconds);
            }

            userRepository.save(user);
            log.warn("Falha de login ({}/{}) para email={}", attempts, maxFailedLoginAttempts, user.getEmail());
            throw new BadCredentialsException("E-mail ou senha inválidos.");
        }

        if (lockoutCleared || user.getFailedLoginAttempts() > 0 || user.getLockedUntil() != null) {
            user.resetLoginLockout();
            userRepository.save(user);
        }

        return issueSessionForUser(user, UUID.randomUUID(), now).session();
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AuthSessionResult refreshSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new BadCredentialsException("Sessão expirada. Faça login novamente.");
        }

        RefreshToken stored = refreshTokenRepository.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
                .orElseThrow(() -> new BadCredentialsException("Sessão expirada. Faça login novamente."));

        Instant now = Instant.now();
        if (stored.getRevokedAt() != null) {
            log.warn(
                    "Tentativa de reutilização de refresh token revogado: userId={}, familyId={}",
                    stored.getUser().getId(),
                    stored.getFamilyId()
            );
            refreshTokenRepository.revokeAllActiveByFamilyId(stored.getFamilyId(), now);
            throw new BadCredentialsException("Sessão invalidada por segurança. Faça login novamente.");
        }

        if (stored.getExpiresAt().isBefore(now)) {
            stored.setRevokedAt(now);
            refreshTokenRepository.save(stored);
            throw new BadCredentialsException("Sessão expirada. Faça login novamente.");
        }

        User user = stored.getUser();
        if (!user.isActive()) {
            refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);
            throw new BadCredentialsException("Conta desativada. Entre em contato com o administrador.");
        }

        IssuedSession issued = issueSessionForUser(user, stored.getFamilyId(), now);
        stored.setRevokedAt(now);
        stored.setReplacedByTokenId(issued.refreshTokenEntity().getId());
        refreshTokenRepository.save(stored);

        return issued.session();
    }

    @Transactional
    public void logoutSession(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokenRepository.findByTokenHash(sha256Hex(rawRefreshToken.trim()))
                .ifPresent(token -> {
                    if (token.getRevokedAt() == null) {
                        token.setRevokedAt(Instant.now());
                        refreshTokenRepository.save(token);
                    }
                });
    }

    @Transactional(readOnly = true)
    public LoginResponse.AuthenticatedUser getCurrentUser(Authentication authentication) {
        User user = resolveAuthenticatedUser(authentication);
        if (!user.isActive()) {
            throw new BadCredentialsException("Conta desativada. Entre em contato com o administrador.");
        }
        return new LoginResponse.AuthenticatedUser(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole().name()
        );
    }

    @Transactional
    public AuthMessageResponse changePassword(Authentication authentication, ChangePasswordRequest request) {
        return updatePasswordAndRevokeSessions(authentication, request).message();
    }

    @Transactional
    public PasswordChangeSessionResult changePasswordWithSession(
            Authentication authentication,
            ChangePasswordRequest request
    ) {
        PasswordUpdateOutcome outcome = updatePasswordAndRevokeSessions(authentication, request);
        AuthSessionResult newSession = issueSessionForUser(outcome.user(), UUID.randomUUID(), outcome.now()).session();
        return new PasswordChangeSessionResult(outcome.message(), newSession);
    }

    private PasswordUpdateOutcome updatePasswordAndRevokeSessions(
            Authentication authentication,
            ChangePasswordRequest request
    ) {
        User user = resolveAuthenticatedUser(authentication);
        if (!user.isActive()) {
            throw new BadCredentialsException("Conta desativada. Entre em contato com o administrador.");
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("Senha atual incorreta.");
        }

        validatePasswordStrength(request.newPassword());

        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new IllegalArgumentException("A nova senha deve ser diferente da senha atual.");
        }

        Instant now = Instant.now();
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.resetLoginLockout();
        userRepository.save(user);
        tokenRepository.markAllUnusedAsUsedByUserId(user.getId(), now);
        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);

        return new PasswordUpdateOutcome(user, now, new AuthMessageResponse("Senha alterada com sucesso."));
    }

    @Transactional
    public AuthMessageResponse requestPasswordReset(ForgotPasswordRequest request) {
        String email = NormalizationUtils.normalizeEmail(request.email());
        userRepository.findByEmailIgnoreCase(email)
                .filter(User::isActive)
                .ifPresent(user -> {
            Instant now = Instant.now();
            tokenRepository.markAllUnusedAsUsedByUserId(user.getId(), now);

            String rawToken = generateSecureToken();
            PasswordResetToken resetToken = new PasswordResetToken();
            resetToken.setUser(user);
            resetToken.setTokenHash(sha256Hex(rawToken));
            resetToken.setExpiresAt(now.plusSeconds(passwordResetExpirationMinutes * 60));
            tokenRepository.save(resetToken);

            String resetUrl = frontendBaseUrl + "/redefinir-senha?token=" + rawToken;
            passwordResetNotifier.sendResetLink(
                    user.getEmail(),
                    user.getName(),
                    resetUrl,
                    passwordResetExpirationMinutes
            );
        });

        return new AuthMessageResponse(
                "Se o e-mail estiver cadastrado, enviaremos as instruções para redefinição de senha."
        );
    }

    @Transactional
    public AuthMessageResponse resetPassword(ResetPasswordRequest request) {
        validatePasswordStrength(request.newPassword());

        String rawToken = NormalizationUtils.trimToNull(request.token());
        if (rawToken == null) {
            throw new IllegalArgumentException("Link de recuperação inválido ou expirado. Solicite um novo link.");
        }

        PasswordResetToken resetToken = tokenRepository.findByTokenHash(sha256Hex(rawToken))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Link de recuperação inválido ou expirado. Solicite um novo link."
                ));

        Instant now = Instant.now();
        if (resetToken.getUsedAt() != null || resetToken.getExpiresAt().isBefore(now)) {
            throw new IllegalArgumentException(
                    "Link de recuperação inválido ou expirado. Solicite um novo link."
            );
        }

        User user = resetToken.getUser();
        if (!user.isActive()) {
            throw new IllegalArgumentException("Conta desativada. Entre em contato com o administrador.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.resetLoginLockout();
        userRepository.save(user);
        resetToken.setUsedAt(now);
        tokenRepository.save(resetToken);
        tokenRepository.markAllUnusedAsUsedByUserId(user.getId(), now);
        refreshTokenRepository.revokeAllActiveByUserId(user.getId(), now);

        return new AuthMessageResponse("Senha redefinida com sucesso. Faça login com sua nova senha.");
    }

    private IssuedSession issueSessionForUser(User user, UUID familyId, Instant now) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("mk-studio-api")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(jwtExpirationSeconds))
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("name", user.getName())
                .claim("scope", user.getRole().name())
                .build();

        JwsHeader jwsHeader = JwsHeader.with(MacAlgorithm.HS256).build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(jwsHeader, claims)).getTokenValue();

        String rawRefreshToken = generateSecureToken();
        RefreshToken refreshToken = new RefreshToken();
        refreshToken.setId(UUID.randomUUID());
        refreshToken.setUser(user);
        refreshToken.setFamilyId(familyId);
        refreshToken.setTokenHash(sha256Hex(rawRefreshToken));
        refreshToken.setExpiresAt(now.plusSeconds(refreshTokenExpirationSeconds));
        refreshTokenRepository.save(refreshToken);

        LoginResponse loginResponse = new LoginResponse(
                accessToken,
                "Bearer",
                jwtExpirationSeconds,
                new LoginResponse.AuthenticatedUser(
                        user.getId(),
                        user.getName(),
                        user.getEmail(),
                        user.getRole().name()
                )
        );
        return new IssuedSession(new AuthSessionResult(loginResponse, rawRefreshToken), refreshToken);
    }

    private record IssuedSession(AuthSessionResult session, RefreshToken refreshTokenEntity) {
    }

    private record PasswordUpdateOutcome(User user, Instant now, AuthMessageResponse message) {
    }

    static String sha256Hex(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("Algoritmo SHA-256 indisponível.", ex);
        }
    }

    private User resolveAuthenticatedUser(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof Jwt jwt) {
            String subject = jwt.getSubject();
            if (subject != null && !subject.isBlank()) {
                try {
                    UUID userId = UUID.fromString(subject);
                    return userRepository.findById(userId)
                            .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));
                } catch (IllegalArgumentException ignored) {
                    // Fallback para o claim de e-mail se subject não for UUID
                }
            }
            String emailClaim = jwt.getClaimAsString("email");
            if (emailClaim != null && !emailClaim.isBlank()) {
                return userRepository.findByEmailIgnoreCase(emailClaim)
                        .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));
            }
        }

        if (authentication != null && authentication.getName() != null) {
            String name = authentication.getName();
            try {
                UUID userId = UUID.fromString(name);
                return userRepository.findById(userId)
                        .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));
            } catch (IllegalArgumentException ignored) {
                return userRepository.findByEmailIgnoreCase(name)
                        .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));
            }
        }

        throw new ResourceNotFoundException("Usuário não encontrado.");
    }

    public static void validatePasswordStrength(String password) {
        if (password == null
                || password.length() < 8
                || password.length() > 128
                || !HAS_LETTER.matcher(password).matches()
                || !HAS_DIGIT.matcher(password).matches()) {
            throw new IllegalArgumentException(
                    "A nova senha deve ter pelo menos 8 caracteres, incluindo letras e números."
            );
        }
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

    private static String buildLockoutMessage(long retryAfterSeconds) {
        long minutes = Math.max(1L, (retryAfterSeconds + 59L) / 60L);
        String unit = minutes == 1L ? "minuto" : "minutos";
        return "Conta temporariamente bloqueada após múltiplas tentativas inválidas. "
                + "Tente novamente em " + minutes + " " + unit + " ou redefina sua senha.";
    }
}
