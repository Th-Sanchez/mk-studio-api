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
                passwordEncoder,
                jwtEncoder,
                notifier,
                3600L,
                30L,
                "https://mkstudio.vercel.app/"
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

        AuthMessageResponse okResp = authService.resetPassword(new ResetPasswordRequest(rawToken, "NovaSenha789"));
        assertThat(okResp.message()).contains("redefinida com sucesso");
        assertThat(passwordEncoder.matches("NovaSenha789", user.getPasswordHash())).isTrue();
        assertThat(validToken.getUsedAt()).isNotNull();
        verify(tokenRepository).markAllUnusedAsUsedByUserId(eq(userId), any(Instant.class));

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
