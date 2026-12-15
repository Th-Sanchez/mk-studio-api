package com.mkstudio.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.auth.PasswordResetTokenRepository;
import com.mkstudio.auth.RefreshTokenRepository;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.user.dto.CreateUserRequest;
import com.mkstudio.user.dto.UpdateUserRequest;
import com.mkstudio.user.dto.UserSummaryResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class AdminUserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private PasswordEncoder passwordEncoder;
    private AdminUserService adminUserService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        adminUserService = new AdminUserService(
                userRepository,
                passwordResetTokenRepository,
                refreshTokenRepository,
                passwordEncoder
        );
    }

    @Test
    void createUserNormalizesEmailEncodesPasswordAndRejectsDuplicatesOrWeakPasswords() {
        when(userRepository.findByEmailIgnoreCase("instrutor@mkstudio.local")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        UserSummaryResponse created = adminUserService.createUser(new CreateUserRequest(
                "  Camila Souza  ",
                " Instrutor@MKStudio.Local ",
                "Instrutor123",
                UserRole.INSTRUCTOR
        ));

        assertThat(created.name()).isEqualTo("Camila Souza");
        assertThat(created.email()).isEqualTo("instrutor@mkstudio.local");
        assertThat(created.role()).isEqualTo(UserRole.INSTRUCTOR);
        assertThat(created.active()).isTrue();

        when(userRepository.findByEmailIgnoreCase("instrutor@mkstudio.local")).thenReturn(Optional.of(new User()));
        assertThatThrownBy(() -> adminUserService.createUser(new CreateUserRequest(
                "Outro",
                "instrutor@mkstudio.local",
                "Instrutor123",
                UserRole.INSTRUCTOR
        ))).isInstanceOf(ConflictException.class);

        when(userRepository.findByEmailIgnoreCase("novo@mkstudio.local")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminUserService.createUser(new CreateUserRequest(
                "Novo",
                "novo@mkstudio.local",
                "somenteletras",
                UserRole.INSTRUCTOR
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("letras e números");
    }

    @Test
    void listUsersMapsUsersInOrder() {
        User admin = buildUser(UUID.randomUUID(), "Admin", "admin@mkstudio.local", UserRole.ADMIN, true);
        User instructor = buildUser(UUID.randomUUID(), "Instrutor", "inst@mkstudio.local", UserRole.INSTRUCTOR, false);
        when(userRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(admin, instructor));

        List<UserSummaryResponse> users = adminUserService.listUsers();

        assertThat(users).hasSize(2);
        assertThat(users.get(0).role()).isEqualTo(UserRole.ADMIN);
        assertThat(users.get(1).role()).isEqualTo(UserRole.INSTRUCTOR);
        assertThat(users.get(1).active()).isFalse();
    }

    @Test
    void updateUserPreventsSelfDeactivationSelfDemotionAndLastAdminRemoval() {
        UUID adminId = UUID.randomUUID();
        UUID secondAdminId = UUID.randomUUID();
        User admin = buildUser(adminId, "Admin Principal", "admin@mkstudio.local", UserRole.ADMIN, true);
        User secondAdmin = buildUser(secondAdminId, "Outro Admin", "admin2@mkstudio.local", UserRole.ADMIN, true);

        JwtAuthenticationToken actorAuth = authFor(adminId, "admin@mkstudio.local");

        assertThatThrownBy(() -> adminUserService.updateUser(
                adminId,
                new UpdateUserRequest(null, null),
                actorAuth
        )).isInstanceOf(IllegalArgumentException.class);

        UUID missingId = UUID.randomUUID();
        when(userRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminUserService.updateUser(
                missingId,
                new UpdateUserRequest(UserRole.INSTRUCTOR, null),
                actorAuth
        )).isInstanceOf(ResourceNotFoundException.class);

        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        assertThatThrownBy(() -> adminUserService.updateUser(
                adminId,
                new UpdateUserRequest(UserRole.INSTRUCTOR, null),
                actorAuth
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("próprio papel");

        assertThatThrownBy(() -> adminUserService.updateUser(
                adminId,
                new UpdateUserRequest(null, false),
                actorAuth
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("própria conta");

        when(userRepository.findById(secondAdminId)).thenReturn(Optional.of(secondAdmin));
        when(userRepository.countByRoleAndActiveTrue(UserRole.ADMIN)).thenReturn(1L);
        assertThatThrownBy(() -> adminUserService.updateUser(
                secondAdminId,
                new UpdateUserRequest(null, false),
                actorAuth
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pelo menos um administrador ativo");

        verify(userRepository, never()).save(any());
    }

    @Test
    void updateUserDeactivatesInstructorAndInvalidatesResetTokens() {
        UUID adminId = UUID.randomUUID();
        UUID instructorId = UUID.randomUUID();
        User instructor = buildUser(instructorId, "Instrutor", "inst@mkstudio.local", UserRole.INSTRUCTOR, true);

        when(userRepository.findById(instructorId)).thenReturn(Optional.of(instructor));
        when(userRepository.save(instructor)).thenReturn(instructor);

        UserSummaryResponse updated = adminUserService.updateUser(
                instructorId,
                new UpdateUserRequest(null, false),
                authFor(adminId, "admin@mkstudio.local")
        );

        assertThat(updated.active()).isFalse();
        verify(passwordResetTokenRepository).markAllUnusedAsUsedByUserId(eq(instructorId), any(Instant.class));
        verify(refreshTokenRepository).revokeAllActiveByUserId(eq(instructorId), any(Instant.class));
    }

    private static User buildUser(UUID id, String name, String email, UserRole role, boolean active) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash("hashed");
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static JwtAuthenticationToken authFor(UUID userId, String email) {
        Jwt jwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(userId.toString())
                .claim("email", email)
                .build();
        return new JwtAuthenticationToken(jwt);
    }
}
