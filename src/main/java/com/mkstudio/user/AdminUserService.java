package com.mkstudio.user;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.auth.AuthService;
import com.mkstudio.auth.PasswordResetTokenRepository;
import com.mkstudio.auth.RefreshTokenRepository;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.user.dto.CreateUserRequest;
import com.mkstudio.user.dto.UpdateUserRequest;
import com.mkstudio.user.dto.UserSummaryResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminUserService {

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;

    public AdminUserService(
            UserRepository userRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UserSummaryResponse> listUsers() {
        return userRepository.findAllByOrderByCreatedAtAsc()
                .stream()
                .map(UserSummaryResponse::from)
                .toList();
    }

    @Transactional
    public UserSummaryResponse createUser(CreateUserRequest request) {
        String name = NormalizationUtils.trimToNull(request.name());
        String email = NormalizationUtils.normalizeEmail(request.email());

        if (name == null) {
            throw new IllegalArgumentException("Nome é obrigatório.");
        }
        if (email == null) {
            throw new IllegalArgumentException("E-mail é obrigatório.");
        }
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new ConflictException("Já existe um usuário cadastrado com este e-mail.");
        }

        AuthService.validatePasswordStrength(request.password());

        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(request.role());
        user.setActive(true);

        return UserSummaryResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserSummaryResponse updateUser(UUID targetUserId, UpdateUserRequest request, Authentication authentication) {
        if (request.role() == null && request.active() == null) {
            throw new IllegalArgumentException("Informe ao menos um campo para atualização (papel ou status).");
        }

        User targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado."));

        UUID actorUserId = AuditActor.from(authentication, null, null).userId();
        if (actorUserId != null && actorUserId.equals(targetUser.getId())) {
            if (request.role() != null && request.role() != targetUser.getRole()) {
                throw new IllegalArgumentException("Você não pode alterar seu próprio papel.");
            }
            if (Boolean.FALSE.equals(request.active())) {
                throw new IllegalArgumentException("Você não pode desativar sua própria conta.");
            }
        }

        boolean wasActiveAdmin = targetUser.getRole() == UserRole.ADMIN && targetUser.isActive();
        UserRole nextRole = request.role() != null ? request.role() : targetUser.getRole();
        boolean nextActive = request.active() != null ? request.active() : targetUser.isActive();

        if (wasActiveAdmin && (nextRole != UserRole.ADMIN || !nextActive)) {
            if (userRepository.countByRoleAndActiveTrue(UserRole.ADMIN) <= 1) {
                throw new IllegalArgumentException("Deve haver pelo menos um administrador ativo.");
            }
        }

        boolean wasActive = targetUser.isActive();
        UserRole previousRole = targetUser.getRole();
        if (request.role() != null) {
            targetUser.setRole(request.role());
        }
        if (request.active() != null) {
            targetUser.setActive(request.active());
        }

        User saved = userRepository.save(targetUser);
        if (wasActive && !saved.isActive()) {
            passwordResetTokenRepository.markAllUnusedAsUsedByUserId(saved.getId(), Instant.now());
            refreshTokenRepository.revokeAllActiveByUserId(saved.getId(), Instant.now());
        } else if (previousRole != saved.getRole()) {
            refreshTokenRepository.revokeAllActiveByUserId(saved.getId(), Instant.now());
        }

        return UserSummaryResponse.from(saved);
    }
}
