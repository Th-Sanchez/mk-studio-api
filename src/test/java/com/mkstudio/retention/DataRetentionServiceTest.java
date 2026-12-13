package com.mkstudio.retention;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.retention.dto.RetentionExecutionResponse;
import com.mkstudio.retention.dto.RetentionPreviewResponse;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class DataRetentionServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-13T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private AuditLogService auditLogService;

    @Test
    void rejectsInactiveDaysLessThanOne() {
        assertThatThrownBy(() -> new DataRetentionService(
                studentRepository, auditLogService, 0, false, 100, FIXED_CLOCK
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("inactive-days");
    }

    @Test
    void previewReturnsCutoffAndCandidatesWithoutDeletingAnything() {
        DataRetentionService service = new DataRetentionService(
                studentRepository, auditLogService, 730, false, 50, FIXED_CLOCK
        );
        Instant cutoff = Instant.parse("2024-12-13T12:00:00Z");
        UUID expiredId = UUID.randomUUID();
        Student expired = buildInactiveStudent(expiredId, "Carlos Antigo", Instant.parse("2024-10-01T12:00:00Z"));

        when(studentRepository.countByStatusAndInactivatedAtLessThanEqual(StudentStatus.INACTIVE, cutoff))
                .thenReturn(1L);
        when(studentRepository.findByStatusAndInactivatedAtLessThanEqualOrderByInactivatedAtAsc(
                StudentStatus.INACTIVE, cutoff, PageRequest.of(0, 50)
        )).thenReturn(List.of(expired));

        RetentionPreviewResponse preview = service.preview();

        assertThat(preview.inactiveDays()).isEqualTo(730);
        assertThat(preview.autoPurgeEnabled()).isFalse();
        assertThat(preview.batchSize()).isEqualTo(50);
        assertThat(preview.cutoffDate()).isEqualTo(cutoff);
        assertThat(preview.eligibleCount()).isEqualTo(1L);
        assertThat(preview.candidates()).hasSize(1);
        assertThat(preview.candidates().getFirst().studentId()).isEqualTo(expiredId);
        assertThat(preview.candidates().getFirst().daysInactive()).isGreaterThanOrEqualTo(800L);

        verify(studentRepository, never()).delete(any());
        verify(auditLogService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void executeDryRunDoesNotDeleteOrRecordAudit() {
        DataRetentionService service = new DataRetentionService(
                studentRepository, auditLogService, 730, false, 100, FIXED_CLOCK
        );
        Instant cutoff = Instant.parse("2024-12-13T12:00:00Z");
        when(studentRepository.countByStatusAndInactivatedAtLessThanEqual(StudentStatus.INACTIVE, cutoff))
                .thenReturn(3L);

        RetentionExecutionResponse result = service.execute(true, AuditActor.system("Personal"));

        assertThat(result.dryRun()).isTrue();
        assertThat(result.eligibleCount()).isEqualTo(3L);
        assertThat(result.purgedCount()).isZero();
        assertThat(result.purgedStudentIds()).isEmpty();

        verify(studentRepository, never()).findByStatusAndInactivatedAtLessThanEqualOrderByInactivatedAtAsc(
                any(), any(), any()
        );
        verify(studentRepository, never()).delete(any());
        verify(auditLogService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void executeWithDryRunFalsePurgesBatchAndRecordsAuditWithFallbackSystemActor() {
        DataRetentionService service = new DataRetentionService(
                studentRepository, auditLogService, 730, true, 100, FIXED_CLOCK
        );
        Instant cutoff = Instant.parse("2024-12-13T12:00:00Z");
        UUID s1Id = UUID.randomUUID();
        UUID s2Id = UUID.randomUUID();
        Instant inactivatedAt = Instant.parse("2024-06-01T10:00:00Z");
        Student s1 = buildInactiveStudent(s1Id, "Aluno Um", inactivatedAt);
        Student s2 = buildInactiveStudent(s2Id, "Aluno Dois", inactivatedAt);

        when(studentRepository.countByStatusAndInactivatedAtLessThanEqual(StudentStatus.INACTIVE, cutoff))
                .thenReturn(2L);
        when(studentRepository.findByStatusAndInactivatedAtLessThanEqualOrderByInactivatedAtAsc(
                StudentStatus.INACTIVE, cutoff, PageRequest.of(0, 100)
        )).thenReturn(List.of(s1, s2));

        RetentionExecutionResponse result = service.execute(false, null);

        assertThat(result.dryRun()).isFalse();
        assertThat(result.eligibleCount()).isEqualTo(2L);
        assertThat(result.purgedCount()).isEqualTo(2);
        assertThat(result.purgedStudentIds()).containsExactly(s1Id, s2Id);
        assertThat(result.executedAt()).isEqualTo(FIXED_NOW);

        verify(studentRepository).delete(s1);
        verify(studentRepository).delete(s2);
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_RETENTION_PURGED),
                eq(s1Id),
                isNull(),
                eq(AuditActor.system("Política de Retenção LGPD")),
                eq("reason=inactive_retention_policy; inactiveDays=730; inactivatedAt=" + inactivatedAt)
        );
        verify(auditLogService).record(
                eq(AuditAction.STUDENT_RETENTION_PURGED),
                eq(s2Id),
                isNull(),
                eq(AuditActor.system("Política de Retenção LGPD")),
                eq("reason=inactive_retention_policy; inactiveDays=730; inactivatedAt=" + inactivatedAt)
        );
    }

    private static Student buildInactiveStudent(UUID id, String fullName, Instant inactivatedAt) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(fullName);
        student.setStatus(StudentStatus.INACTIVE);
        student.setInactivatedAt(inactivatedAt);
        return student;
    }
}
