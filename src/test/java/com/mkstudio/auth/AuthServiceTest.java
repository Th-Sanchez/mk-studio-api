package com.mkstudio.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import com.mkstudio.user.UserRole;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository tokenRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private JwtEncoder jwtEncoder;

    @Mock
    private PasswordResetNotifier notifier;

    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        authService = new AuthService(
                userRepository,
                tokenRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtEncoder,
                notifier,
                900L,
                604800L,
                30L,
                "https://mkstudio.vercel.app/",
                3,
                15L
        );
    }

    @Test
    void changePasswordUpdatesHashInvalidatesResetTokensAndValidatesRules() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "admin@mkstudio.local", "SenhaAntiga123");
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(userId.toString())
                .claim("email", user.getEmail())
                .build();
        JwtAuthenticationToken auth = new JwtAuthenticationToken(jwt);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.changePassword(auth, new ChangePasswordRequest("Errada123", "NovaSenha123")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Senha atual incorreta");

        assertThatThrownBy(() -> authService.changePassword(auth, new ChangePasswordRequest("SenhaAntiga123", "somenteletras")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("letras e números");

        assertThatThrownBy(() -> authService.changePassword(auth, new ChangePasswordRequest("SenhaAntiga123", "SenhaAntiga123")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("diferente");

        AuthMessageResponse response = authService.changePassword(
                auth,
                new ChangePasswordRequest("SenhaAntiga123", "NovaSenha456")
        );

        assertThat(response.message()).contains("sucesso");
        assertThat(passwordEncoder.matches("NovaSenha456", user.getPasswordHash())).isTrue();
        verify(userRepository).save(user);
        verify(tokenRepository).markAllUnusedAsUsedByUserId(eq(userId), any(Instant.class));
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(userId), any(Instant.class));
    }

    @Test
    void requestPasswordResetStoresHashedTokenAndSendsLinkWithNormalizedBaseUrl() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "admin@mkstudio.local", "Senha123");
        when(userRepository.findByEmailIgnoreCase("admin@mkstudio.local")).thenReturn(Optional.of(user));

        AuthMessageResponse knownResp = authService.requestPasswordReset(
                new ForgotPasswordRequest("  ADMIN@MKSTUDIO.LOCAL ")
        );
        assertThat(knownResp.message()).contains("Se o e-mail estiver cadastrado");

        verify(tokenRepository).markAllUnusedAsUsedByUserId(eq(userId), any(Instant.class));

        ArgumentCaptor<PasswordResetToken> tokenCaptor = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(tokenCaptor.capture());
        PasswordResetToken saved = tokenCaptor.getValue();
        assertThat(saved.getTokenHash()).hasSize(64);
        assertThat(saved.getExpiresAt()).isAfter(Instant.now().plusSeconds(25 * 60));

        ArgumentCaptor<String> urlCaptor = ArgumentCaptor.forClass(String.class);
        verify(notifier).sendResetLink(eq("admin@mkstudio.local"), eq("Personal MK"), urlCaptor.capture(), eq(30L));
        String resetUrl = urlCaptor.getValue();
        assertThat(resetUrl).startsWith("https://mkstudio.vercel.app/redefinir-senha?token=");
        String rawToken = resetUrl.substring(resetUrl.indexOf("token=") + 6);
        assertThat(rawToken).isNotEqualTo(saved.getTokenHash());
        assertThat(AuthService.sha256Hex(rawToken)).isEqualTo(saved.getTokenHash());

        when(userRepository.findByEmailIgnoreCase("desconhecido@mkstudio.local")).thenReturn(Optional.empty());
        AuthMessageResponse unknownResp = authService.requestPasswordReset(
                new ForgotPasswordRequest("desconhecido@mkstudio.local")
        );
        assertThat(unknownResp.message()).isEqualTo(knownResp.message());
        verify(notifier, never()).sendResetLink(eq("desconhecido@mkstudio.local"), any(), any(), anyLong());
    }

    @Test
    void resetPasswordUpdatesPasswordMarksTokenUsedAndRejectsExpiredOrUsedTokens() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "admin@mkstudio.local", "SenhaAntiga123");
        String rawToken = "valid-reset-token-123";
        String tokenHash = AuthService.sha256Hex(rawToken);

        PasswordResetToken validToken = new PasswordResetToken();
        validToken.setId(UUID.randomUUID());
        validToken.setUser(user);
        validToken.setTokenHash(tokenHash);
        validToken.setExpiresAt(Instant.now().plusSeconds(600));

        when(tokenRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(validToken));
        user.setFailedLoginAttempts((short) 3);
        user.setLockedUntil(Instant.now().plusSeconds(900));

        AuthMessageResponse okResp = authService.resetPassword(new ResetPasswordRequest(rawToken, "NovaSenha789"));
        assertThat(okResp.message()).contains("redefinida com sucesso");
        assertThat(passwordEncoder.matches("NovaSenha789", user.getPasswordHash())).isTrue();
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        assertThat(validToken.getUsedAt()).isNotNull();
        verify(tokenRepository).markAllUnusedAsUsedByUserId(eq(userId), any(Instant.class));
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(userId), any(Instant.class));

        // Token já utilizado deve ser rejeitado
        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest(rawToken, "OutraSenha999")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido ou expirado");

        // Token expirado deve ser rejeitado
        PasswordResetToken expiredToken = new PasswordResetToken();
        expiredToken.setUser(user);
        expiredToken.setTokenHash(AuthService.sha256Hex("expired-token"));
        expiredToken.setExpiresAt(Instant.now().minusSeconds(60));
        when(tokenRepository.findByTokenHash(expiredToken.getTokenHash())).thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest("expired-token", "OutraSenha999")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido ou expirado");

        // Token inexistente deve ser rejeitado
        when(tokenRepository.findByTokenHash(AuthService.sha256Hex("missing-token"))).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.resetPassword(new ResetPasswordRequest("missing-token", "OutraSenha999")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inválido ou expirado");
    }

    @Test
    void loginLocksAccountAfterMaxFailedAttemptsAndRejectsEvenCorrectPasswordWhileLocked() {
        User user = buildUser(UUID.randomUUID(), "admin@mkstudio.local", "SenhaCerta123");
        when(userRepository.findByEmailIgnoreCase("admin@mkstudio.local")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@mkstudio.local", "errada1")))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(user.getFailedLoginAttempts()).isEqualTo((short) 1);
        assertThat(user.getLockedUntil()).isNull();

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@mkstudio.local", "errada2")))
                .isInstanceOf(BadCredentialsException.class);
        assertThat(user.getFailedLoginAttempts()).isEqualTo((short) 2);
        assertThat(user.getLockedUntil()).isNull();

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@mkstudio.local", "errada3")))
                .isInstanceOf(AccountLockedException.class)
                .satisfies(ex -> assertThat(((AccountLockedException) ex).getRetryAfterSeconds()).isEqualTo(900L));
        assertThat(user.getFailedLoginAttempts()).isEqualTo((short) 3);
        assertThat(user.getLockedUntil()).isAfter(Instant.now().plusSeconds(850));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin@mkstudio.local", "SenhaCerta123")))
                .isInstanceOf(AccountLockedException.class)
                .hasMessageContaining("bloqueada");
        verify(jwtEncoder, never()).encode(any());
    }

    @Test
    void loginResetsCounterAfterSuccessfulLoginAndAllowsLoginOnceLockoutExpires() {
        User user = buildUser(UUID.randomUUID(), "admin@mkstudio.local", "SenhaCerta123");
        user.setFailedLoginAttempts((short) 2);
        user.setLockedUntil(Instant.now().minusSeconds(10));
        when(userRepository.findByEmailIgnoreCase("admin@mkstudio.local")).thenReturn(Optional.of(user));

        Jwt encodedJwt = Jwt.withTokenValue("tok-reset-ok")
                .header("alg", "HS256")
                .subject(user.getId().toString())
                .build();
        when(jwtEncoder.encode(any())).thenReturn(encodedJwt);

        LoginResponse response = authService.login(new LoginRequest("admin@mkstudio.local", "SenhaCerta123"));
        assertThat(response.accessToken()).isEqualTo("tok-reset-ok");
        assertThat(user.getFailedLoginAttempts()).isZero();
        assertThat(user.getLockedUntil()).isNull();
        verify(userRepository).save(user);
    }

    @Test
    void loginAndPasswordResetRejectInactiveUser() {
        User inactiveUser = buildUser(UUID.randomUUID(), "inativo@mkstudio.local", "SenhaCerta123");
        inactiveUser.setRole(UserRole.INSTRUCTOR);
        inactiveUser.setActive(false);

        when(userRepository.findByEmailIgnoreCase("inativo@mkstudio.local")).thenReturn(Optional.of(inactiveUser));

        assertThatThrownBy(() -> authService.login(new LoginRequest("inativo@mkstudio.local", "SenhaCerta123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("desativada");
        verify(jwtEncoder, never()).encode(any());

        authService.requestPasswordReset(new ForgotPasswordRequest("inativo@mkstudio.local"));
        verify(tokenRepository, never()).save(any());
        verify(notifier, never()).sendResetLink(any(), any(), any(), anyLong());
    }

    @Test
    void loginWithSessionPersistsHashedRefreshTokenAndRotatesOnRefresh() {
        UUID userId = UUID.randomUUID();
        User user = buildUser(userId, "admin@mkstudio.local", "SenhaCerta123");
        when(userRepository.findByEmailIgnoreCase("admin@mkstudio.local")).thenReturn(Optional.of(user));

        Jwt encodedJwt = Jwt.withTokenValue("jwt-access-1")
                .header("alg", "HS256")
                .subject(userId.toString())
                .build();
        when(jwtEncoder.encode(any())).thenReturn(encodedJwt);

        AuthSessionResult loginResult = authService.loginWithSession(
                new LoginRequest("admin@mkstudio.local", "SenhaCerta123")
        );
        assertThat(loginResult.response().accessToken()).isEqualTo("jwt-access-1");
        assertThat(loginResult.refreshToken()).isNotBlank();

        ArgumentCaptor<RefreshToken> savedCaptor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(savedCaptor.capture());
        RefreshToken initialToken = savedCaptor.getValue();
        assertThat(initialToken.getTokenHash()).isEqualTo(AuthService.sha256Hex(loginResult.refreshToken()));
        assertThat(initialToken.getTokenHash()).isNotEqualTo(loginResult.refreshToken());

        // Refresh rotaciona o token na mesma família
        when(refreshTokenRepository.findByTokenHash(initialToken.getTokenHash()))
                .thenReturn(Optional.of(initialToken));
        AuthSessionResult rotated = authService.refreshSession(loginResult.refreshToken());
        assertThat(rotated.refreshToken()).isNotEqualTo(loginResult.refreshToken());
        assertThat(initialToken.getRevokedAt()).isNotNull();
        assertThat(initialToken.getReplacedByTokenId()).isNotNull();

        // Reutilização do token já revogado invalida toda a família
        assertThatThrownBy(() -> authService.refreshSession(loginResult.refreshToken()))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("segurança");
        verify(refreshTokenRepository).revokeAllActiveByFamilyId(eq(initialToken.getFamilyId()), any(Instant.class));
    }

    @Test
    void logoutSessionRevokesActiveRefreshTokenAndRejectsExpiredRefresh() {
        User user = buildUser(UUID.randomUUID(), "admin@mkstudio.local", "SenhaCerta123");
        RefreshToken activeToken = new RefreshToken();
        activeToken.setId(UUID.randomUUID());
        activeToken.setUser(user);
        activeToken.setFamilyId(UUID.randomUUID());
        activeToken.setTokenHash(AuthService.sha256Hex("raw-refresh"));
        activeToken.setExpiresAt(Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(activeToken.getTokenHash()))
                .thenReturn(Optional.of(activeToken));

        authService.logoutSession("raw-refresh");
        assertThat(activeToken.getRevokedAt()).isNotNull();
        verify(refreshTokenRepository).save(activeToken);

        RefreshToken expiredToken = new RefreshToken();
        expiredToken.setId(UUID.randomUUID());
        expiredToken.setUser(user);
        expiredToken.setFamilyId(UUID.randomUUID());
        expiredToken.setTokenHash(AuthService.sha256Hex("expired-refresh"));
        expiredToken.setExpiresAt(Instant.now().minusSeconds(30));

        when(refreshTokenRepository.findByTokenHash(expiredToken.getTokenHash()))
                .thenReturn(Optional.of(expiredToken));

        assertThatThrownBy(() -> authService.refreshSession("expired-refresh"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("expirada");
    }

    private User buildUser(UUID id, String email, String rawPassword) {
        User user = new User();
        user.setId(id);
        user.setName("Personal MK");
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRole(UserRole.ADMIN);
        return user;
    }
}
