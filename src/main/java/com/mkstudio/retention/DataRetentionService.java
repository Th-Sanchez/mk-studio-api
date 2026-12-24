package com.mkstudio.retention;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.photo.EvolutionPhotoService;
import com.mkstudio.retention.dto.RetentionCandidateResponse;
import com.mkstudio.retention.dto.RetentionExecutionResponse;
import com.mkstudio.retention.dto.RetentionPreviewResponse;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executa a política de retenção e expurgo de alunos inativos após o prazo configurado.
 */
@Service
public class DataRetentionService {

    private static final Logger log = LoggerFactory.getLogger(DataRetentionService.class);
    private static final int MIN_BATCH_SIZE = 1;
    private static final int MAX_BATCH_SIZE = 500;
    private static final String SYSTEM_ACTOR_NAME = "Política de Retenção LGPD";

    private final StudentRepository studentRepository;
    private final AuditLogService auditLogService;
    private final EvolutionPhotoService evolutionPhotoService;
    private final int inactiveDays;
    private final boolean autoPurgeEnabled;
    private final int batchSize;
    private final Clock clock;

    @Autowired
    public DataRetentionService(
            StudentRepository studentRepository,
            AuditLogService auditLogService,
            ObjectProvider<EvolutionPhotoService> evolutionPhotoServiceProvider,
            @Value("${app.retention.inactive-days:730}") int inactiveDays,
            @Value("${app.retention.auto-purge-enabled:false}") boolean autoPurgeEnabled,
            @Value("${app.retention.batch-size:100}") int batchSize
    ) {
        this(
                studentRepository,
                auditLogService,
                evolutionPhotoServiceProvider != null ? evolutionPhotoServiceProvider.getIfAvailable() : null,
                inactiveDays,
                autoPurgeEnabled,
                batchSize,
                Clock.systemUTC()
        );
    }

    DataRetentionService(
            StudentRepository studentRepository,
            AuditLogService auditLogService,
            int inactiveDays,
            boolean autoPurgeEnabled,
            int batchSize,
            Clock clock
    ) {
        this(studentRepository, auditLogService, null, inactiveDays, autoPurgeEnabled, batchSize, clock);
    }

    DataRetentionService(
            StudentRepository studentRepository,
            AuditLogService auditLogService,
            EvolutionPhotoService evolutionPhotoService,
            int inactiveDays,
            boolean autoPurgeEnabled,
            int batchSize,
            Clock clock
    ) {
        if (inactiveDays < 1) {
            throw new IllegalArgumentException(
                    "app.retention.inactive-days deve ser maior ou igual a 1."
            );
        }
        this.studentRepository = studentRepository;
        this.auditLogService = auditLogService;
        this.evolutionPhotoService = evolutionPhotoService;
        this.inactiveDays = inactiveDays;
        this.autoPurgeEnabled = autoPurgeEnabled;
        this.batchSize = Math.min(MAX_BATCH_SIZE, Math.max(MIN_BATCH_SIZE, batchSize));
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RetentionPreviewResponse preview() {
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofDays(inactiveDays));

        long eligibleCount = studentRepository.countByStatusAndInactivatedAtLessThanEqual(
                StudentStatus.INACTIVE,
                cutoff
        );
        List<Student> batch = studentRepository
                .findByStatusAndInactivatedAtLessThanEqualOrderByInactivatedAtAsc(
                        StudentStatus.INACTIVE,
                        cutoff,
                        PageRequest.of(0, batchSize)
                );

        List<RetentionCandidateResponse> candidates = batch.stream()
                .map(student -> new RetentionCandidateResponse(
                        student.getId(),
                        student.getFullName(),
                        student.getInactivatedAt(),
                        Math.max(0, Duration.between(student.getInactivatedAt(), now).toDays())
                ))
                .toList();

        return new RetentionPreviewResponse(
                inactiveDays,
                autoPurgeEnabled,
                batchSize,
                cutoff,
                eligibleCount,
                candidates
        );
    }

    @Transactional
    public RetentionExecutionResponse execute(boolean dryRun, AuditActor actor) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofDays(inactiveDays));

        long eligibleCount = studentRepository.countByStatusAndInactivatedAtLessThanEqual(
                StudentStatus.INACTIVE,
                cutoff
        );
        if (dryRun) {
            return new RetentionExecutionResponse(
                    true,
                    inactiveDays,
                    cutoff,
                    eligibleCount,
                    0,
                    List.of(),
                    now
            );
        }

        List<Student> batch = studentRepository
                .findByStatusAndInactivatedAtLessThanEqualOrderByInactivatedAtAsc(
                        StudentStatus.INACTIVE,
                        cutoff,
                        PageRequest.of(0, batchSize)
                );

        AuditActor effectiveActor = actor != null ? actor : AuditActor.system(SYSTEM_ACTOR_NAME);

        for (Student student : batch) {
            if (evolutionPhotoService != null) {
                evolutionPhotoService.deleteAllForStudent(student.getId());
            }
            studentRepository.delete(student);
            String details = "reason=inactive_retention_policy; inactiveDays="
                    + inactiveDays
                    + "; inactivatedAt="
                    + student.getInactivatedAt();
            auditLogService.record(
                    AuditAction.STUDENT_RETENTION_PURGED,
                    student.getId(),
                    null,
                    effectiveActor,
                    details
            );
        }

        List<UUID> purgedIds = batch.stream().map(Student::getId).toList();
        if (!purgedIds.isEmpty()) {
            log.info(
                    "Política de retenção LGPD executada: {} aluno(s) inativo(s) há >= {} dia(s) (corte {}) removidos.",
                    purgedIds.size(),
                    inactiveDays,
                    cutoff
            );
        }

        return new RetentionExecutionResponse(
                false,
                inactiveDays,
                cutoff,
                eligibleCount,
                purgedIds.size(),
                purgedIds,
                now
        );
    }
}
