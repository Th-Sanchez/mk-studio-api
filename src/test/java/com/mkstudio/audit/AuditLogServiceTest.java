package com.mkstudio.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.student.dto.PagedResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceTest {

    @Mock
    private AuditLogRepository auditLogRepository;

    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        auditLogService = new AuditLogService(auditLogRepository);
    }

    @Test
    void recordPersistsNormalizedAndTruncatedEntry() {
        UUID studentId = UUID.randomUUID();
        UUID anamnesisId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        AuditActor actor = new AuditActor(
                actorId,
                "  " + "a".repeat(200) + " ",
                "n".repeat(150),
                "1".repeat(80),
                "ua-".repeat(150)
        );

        auditLogService.record(
                AuditAction.ASSESSMENT_UPDATED,
                studentId,
                anamnesisId,
                actor,
                "  " + "d".repeat(600) + "  "
        );

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(captor.capture());

        AuditLog saved = captor.getValue();
        assertThat(saved.getAction()).isEqualTo(AuditAction.ASSESSMENT_UPDATED);
        assertThat(saved.getStudentId()).isEqualTo(studentId);
        assertThat(saved.getAnamnesisId()).isEqualTo(anamnesisId);
        assertThat(saved.getActorUserId()).isEqualTo(actorId);
        assertThat(saved.getActorEmail()).hasSize(160);
        assertThat(saved.getActorName()).hasSize(120);
        assertThat(saved.getActorIp()).hasSize(64);
        assertThat(saved.getActorUserAgent()).hasSize(300);
        assertThat(saved.getDetails()).hasSize(500);
    }

    @Test
    void listClampsPaginationAndMapsResponses() {
        UUID studentId = UUID.randomUUID();
        AuditLog log = new AuditLog();
        log.setId(UUID.randomUUID());
        log.setAction(AuditAction.STUDENT_VIEWED);
        log.setStudentId(studentId);
        log.setActorEmail("admin@mkstudio.com");
        log.setActorName("Personal MK");
        log.setActorIp("203.0.113.5");
        log.setCreatedAt(Instant.parse("2026-12-12T12:00:00Z"));

        when(auditLogRepository.search(eq(studentId), eq(AuditAction.STUDENT_VIEWED), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(log)));

        PagedResponse<AuditLogResponse> result =
                auditLogService.list(studentId, AuditAction.STUDENT_VIEWED, -1, 500);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(auditLogRepository).search(eq(studentId), eq(AuditAction.STUDENT_VIEWED), pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertThat(pageable.getPageNumber()).isEqualTo(0);
        assertThat(pageable.getPageSize()).isEqualTo(100);
        assertThat(pageable.getSort().getOrderFor("createdAt").getDirection()).isEqualTo(Sort.Direction.DESC);

        assertThat(result.content()).hasSize(1);
        AuditLogResponse item = result.content().get(0);
        assertThat(item.action()).isEqualTo(AuditAction.STUDENT_VIEWED);
        assertThat(item.studentId()).isEqualTo(studentId);
        assertThat(item.actorEmail()).isEqualTo("admin@mkstudio.com");
    }

    @Test
    void auditActorExtractsClaimsFromJwtAndHandlesNonUuidSubject() {
        UUID userId = UUID.randomUUID();
        Jwt validJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject(userId.toString())
                .claim("email", "personal@mkstudio.com")
                .claim("name", "Personal MK")
                .build();

        AuditActor validActor = AuditActor.from(new JwtAuthenticationToken(validJwt), "198.51.100.1", "Chrome");
        assertThat(validActor.userId()).isEqualTo(userId);
        assertThat(validActor.email()).isEqualTo("personal@mkstudio.com");
        assertThat(validActor.name()).isEqualTo("Personal MK");
        assertThat(validActor.ip()).isEqualTo("198.51.100.1");
        assertThat(validActor.userAgent()).isEqualTo("Chrome");

        Jwt nonUuidJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject("not-a-uuid")
                .claim("email", "legacy@mkstudio.com")
                .build();
        AuditActor fallbackActor = AuditActor.from(new JwtAuthenticationToken(nonUuidJwt), "127.0.0.1", null);
        assertThat(fallbackActor.userId()).isNull();
        assertThat(fallbackActor.email()).isEqualTo("legacy@mkstudio.com");
    }
}
