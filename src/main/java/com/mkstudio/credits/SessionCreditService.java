package com.mkstudio.credits;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.credits.dto.AdjustCreditsRequest;
import com.mkstudio.credits.dto.CreateSessionPackageRequest;
import com.mkstudio.credits.dto.CreditTransactionResponse;
import com.mkstudio.credits.dto.SessionPackageResponse;
import com.mkstudio.credits.dto.StudentCreditsSummaryResponse;
import com.mkstudio.portal.StudentSessionRequest;
import com.mkstudio.portal.StudentSessionRequestRepository;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.settings.StudioSettingsService;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionCreditService {

    private final StudentSessionPackageRepository packageRepository;
    private final SessionCreditTransactionRepository transactionRepository;
    private final StudentRepository studentRepository;
    private final StudentSessionRequestRepository sessionRequestRepository;
    private final AuditLogService auditLogService;
    private final int cancellationNoticeHours;
    private final ZoneId zoneId;
    private final Clock clock;
    private final StudioSettingsService studioSettingsService;

    @Autowired
    public SessionCreditService(
            StudentSessionPackageRepository packageRepository,
            SessionCreditTransactionRepository transactionRepository,
            StudentRepository studentRepository,
            StudentSessionRequestRepository sessionRequestRepository,
            AuditLogService auditLogService,
            ObjectProvider<StudioSettingsService> studioSettingsServiceProvider,
            @Value("${app.credits.cancellation-notice-hours:12}") int cancellationNoticeHours,
            @Value("${app.credits.timezone:America/Sao_Paulo}") String timezone
    ) {
        this(
                packageRepository,
                transactionRepository,
                studentRepository,
                sessionRequestRepository,
                auditLogService,
                cancellationNoticeHours,
                timezone,
                Clock.systemUTC(),
                studioSettingsServiceProvider != null ? studioSettingsServiceProvider.getIfAvailable() : null
        );
    }

    SessionCreditService(
            StudentSessionPackageRepository packageRepository,
            SessionCreditTransactionRepository transactionRepository,
            StudentRepository studentRepository,
            StudentSessionRequestRepository sessionRequestRepository,
            AuditLogService auditLogService,
            int cancellationNoticeHours,
            String timezone,
            Clock clock
    ) {
        this(
                packageRepository,
                transactionRepository,
                studentRepository,
                sessionRequestRepository,
                auditLogService,
                cancellationNoticeHours,
                timezone,
                clock,
                null
        );
    }

    SessionCreditService(
            StudentSessionPackageRepository packageRepository,
            SessionCreditTransactionRepository transactionRepository,
            StudentRepository studentRepository,
            StudentSessionRequestRepository sessionRequestRepository,
            AuditLogService auditLogService,
            int cancellationNoticeHours,
            String timezone,
            Clock clock,
            StudioSettingsService studioSettingsService
    ) {
        this.packageRepository = packageRepository;
        this.transactionRepository = transactionRepository;
        this.studentRepository = studentRepository;
        this.sessionRequestRepository = sessionRequestRepository;
        this.auditLogService = auditLogService;
        this.cancellationNoticeHours = Math.max(0, cancellationNoticeHours);
        this.zoneId = resolveZoneId(timezone);
        this.clock = clock;
        this.studioSettingsService = studioSettingsService;
    }

    private int effectiveCancellationNoticeHours() {
        return studioSettingsService != null
                ? studioSettingsService.getCancellationNoticeHours()
                : cancellationNoticeHours;
    }

    @Transactional
    public StudentCreditsSummaryResponse getStudentCreditsSummary(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        expireStalePackages(studentId, today);

        List<StudentSessionPackage> packages = packageRepository
                .findAllByStudentIdOrderByCreatedAtDesc(studentId);
        List<SessionCreditTransaction> transactions = transactionRepository
                .findTop50ByStudentIdOrderByCreatedAtDesc(studentId);

        int packageCreditsRemaining = 0;
        int activePackagesCount = 0;
        for (StudentSessionPackage pkg : packages) {
            if (pkg.getStatus() == SessionPackageStatus.ACTIVE
                    && pkg.getRemainingCredits() > 0
                    && (pkg.getExpiresAt() == null || !pkg.getExpiresAt().isBefore(today))) {
                packageCreditsRemaining += pkg.getRemainingCredits();
                activePackagesCount++;
            }
        }
        int makeupCreditsRemaining = Math.max(0, transactionRepository.sumMakeupCredits(studentId));

        return new StudentCreditsSummaryResponse(
                studentId,
                packageCreditsRemaining,
                makeupCreditsRemaining,
                packageCreditsRemaining + makeupCreditsRemaining,
                activePackagesCount,
                effectiveCancellationNoticeHours(),
                packages.stream().map(SessionPackageResponse::from).toList(),
                transactions.stream().map(CreditTransactionResponse::from).toList()
        );
    }

    @Transactional
    public SessionPackageResponse createPackage(
            UUID studentId,
            CreateSessionPackageRequest request,
            AuditActor actor
    ) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        if (request.expiresAt() != null && request.expiresAt().isBefore(today)) {
            throw new IllegalArgumentException("A data de validade deve ser igual ou posterior à data atual.");
        }

        expireStalePackages(studentId, today);

        StudentSessionPackage pkg = new StudentSessionPackage();
        pkg.setStudent(student);
        pkg.setName(request.name().trim());
        pkg.setTotalCredits(request.totalCredits());
        pkg.setRemainingCredits(request.totalCredits());
        pkg.setPriceCents(request.priceCents());
        pkg.setExpiresAt(request.expiresAt());
        pkg.setStatus(SessionPackageStatus.ACTIVE);
        pkg.setNotes(NormalizationUtils.trimToNull(request.notes()));
        if (actor != null) {
            pkg.setCreatedByUserId(actor.userId());
            pkg.setCreatedByName(resolveActorDisplayName(actor));
        }

        StudentSessionPackage saved = packageRepository.save(pkg);
        int balanceAfter = computeTotalBalance(studentId, today);

        saveTransaction(
                student,
                saved,
                null,
                CreditBucket.PACKAGE,
                CreditTransactionType.PACKAGE_PURCHASE,
                saved.getTotalCredits(),
                balanceAfter,
                "Pacote contratado: " + saved.getName(),
                actor
        );

        auditLogService.record(
                AuditAction.SESSION_PACKAGE_CREATED,
                studentId,
                null,
                actor,
                "packageId=" + saved.getId()
                        + "; name=" + saved.getName()
                        + "; credits=" + saved.getTotalCredits()
        );

        return SessionPackageResponse.from(saved);
    }

    @Transactional
    public SessionPackageResponse cancelPackage(UUID studentId, UUID packageId, AuditActor actor) {
        StudentSessionPackage pkg = packageRepository.findByIdAndStudentId(packageId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Pacote de aulas não encontrado."));

        if (pkg.getStatus() != SessionPackageStatus.ACTIVE) {
            throw new IllegalArgumentException("Apenas pacotes ativos podem ser cancelados.");
        }

        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        int remaining = pkg.getRemainingCredits();
        pkg.setStatus(SessionPackageStatus.CANCELED);
        pkg.setRemainingCredits(0);
        StudentSessionPackage saved = packageRepository.save(pkg);

        if (remaining > 0) {
            int balanceAfter = computeTotalBalance(studentId, today);
            saveTransaction(
                    saved.getStudent(),
                    saved,
                    null,
                    CreditBucket.PACKAGE,
                    CreditTransactionType.PACKAGE_CANCELED,
                    -remaining,
                    balanceAfter,
                    "Cancelamento do pacote: " + saved.getName(),
                    actor
            );
        }

        auditLogService.record(
                AuditAction.SESSION_PACKAGE_CANCELED,
                studentId,
                null,
                actor,
                "packageId=" + saved.getId() + "; canceledCredits=" + remaining
        );

        return SessionPackageResponse.from(saved);
    }

    @Transactional
    public StudentCreditsSummaryResponse adjustMakeupCredits(
            UUID studentId,
            AdjustCreditsRequest request,
            AuditActor actor
    ) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        int delta = request.delta();
        if (delta == 0) {
            throw new IllegalArgumentException("A quantidade do ajuste deve ser diferente de zero.");
        }

        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        expireStalePackages(studentId, today);

        int currentMakeup = transactionRepository.sumMakeupCredits(studentId);
        if (currentMakeup + delta < 0) {
            throw new IllegalArgumentException("Saldo de créditos de reposição não pode ficar negativo.");
        }

        CreditTransactionType type = delta > 0
                ? CreditTransactionType.MANUAL_CREDIT
                : CreditTransactionType.MANUAL_DEBIT;
        int balanceAfter = computeTotalBalance(studentId, today) + delta;

        saveTransaction(
                student,
                null,
                null,
                CreditBucket.MAKEUP,
                type,
                delta,
                Math.max(0, balanceAfter),
                request.reason().trim(),
                actor
        );

        auditLogService.record(
                AuditAction.SESSION_CREDIT_ADJUSTED,
                studentId,
                null,
                actor,
                "bucket=MAKEUP; delta=" + delta + "; reason=" + request.reason().trim()
        );

        return getStudentCreditsSummary(studentId);
    }

    @Transactional
    public void handleAttendanceTransition(
            TrainingSession session,
            TrainingSessionStatus previousStatus,
            TrainingSessionStatus newStatus,
            AuditActor actor
    ) {
        if (previousStatus == newStatus) {
            return;
        }

        Student student = session.getStudent();
        UUID studentId = student.getId();
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        expireStalePackages(studentId, today);

        List<SessionCreditTransaction> sessionTxs = transactionRepository
                .findAllBySessionIdOrderByCreatedAtAsc(session.getId());

        long consumedCount = sessionTxs.stream()
                .filter(t -> t.getTransactionType() == CreditTransactionType.SESSION_CONSUMED)
                .count();
        long refundedCount = sessionTxs.stream()
                .filter(t -> t.getTransactionType() == CreditTransactionType.SESSION_REFUND)
                .count();
        boolean hasActiveConsumption = consumedCount > refundedCount;

        long makeupGrantedCount = sessionTxs.stream()
                .filter(t -> t.getTransactionType() == CreditTransactionType.MAKEUP_GRANTED)
                .count();
        long makeupReversedCount = sessionTxs.stream()
                .filter(t -> t.getTransactionType() == CreditTransactionType.MAKEUP_REVERSED)
                .count();
        boolean hasActiveMakeupGrant = makeupGrantedCount > makeupReversedCount;

        if (newStatus == TrainingSessionStatus.COMPLETED) {
            if (hasActiveMakeupGrant && transactionRepository.sumMakeupCredits(studentId) > 0) {
                int balanceAfter = Math.max(0, computeTotalBalance(studentId, today) - 1);
                saveTransaction(
                        student,
                        null,
                        session,
                        CreditBucket.MAKEUP,
                        CreditTransactionType.MAKEUP_REVERSED,
                        -1,
                        balanceAfter,
                        "Sessão concluída após cancelamento",
                        actor
                );
            }

            if (!hasActiveConsumption) {
                int makeupAvailable = transactionRepository.sumMakeupCredits(studentId);
                if (makeupAvailable > 0) {
                    int balanceAfter = Math.max(0, computeTotalBalance(studentId, today) - 1);
                    saveTransaction(
                            student,
                            null,
                            session,
                            CreditBucket.MAKEUP,
                            CreditTransactionType.SESSION_CONSUMED,
                            -1,
                            balanceAfter,
                            "Baixa de crédito de reposição — sessão " + session.getSessionDate(),
                            actor
                    );
                    auditLogService.record(
                            AuditAction.SESSION_CREDIT_CONSUMED,
                            studentId,
                            null,
                            actor,
                            "sessionId=" + session.getId() + "; bucket=MAKEUP"
                    );
                } else {
                    List<StudentSessionPackage> consumable = packageRepository
                            .findConsumablePackages(studentId, today);
                    if (!consumable.isEmpty()) {
                        StudentSessionPackage pkg = consumable.getFirst();
                        int nextRemaining = pkg.getRemainingCredits() - 1;
                        pkg.setRemainingCredits(nextRemaining);
                        if (nextRemaining == 0) {
                            pkg.setStatus(SessionPackageStatus.EXHAUSTED);
                        }
                        packageRepository.save(pkg);

                        int balanceAfter = computeTotalBalance(studentId, today);
                        saveTransaction(
                                student,
                                pkg,
                                session,
                                CreditBucket.PACKAGE,
                                CreditTransactionType.SESSION_CONSUMED,
                                -1,
                                balanceAfter,
                                "Baixa de aula do pacote " + pkg.getName(),
                                actor
                        );
                        auditLogService.record(
                                AuditAction.SESSION_CREDIT_CONSUMED,
                                studentId,
                                null,
                                actor,
                                "sessionId=" + session.getId()
                                        + "; bucket=PACKAGE; packageId=" + pkg.getId()
                        );
                    }
                }
            }
            return;
        }

        if (previousStatus == TrainingSessionStatus.COMPLETED) {
            if (hasActiveConsumption) {
                SessionCreditTransaction lastConsumed = sessionTxs.stream()
                        .filter(t -> t.getTransactionType() == CreditTransactionType.SESSION_CONSUMED)
                        .reduce((first, second) -> second)
                        .orElse(null);

                if (lastConsumed != null) {
                    if (lastConsumed.getBucket() == CreditBucket.MAKEUP) {
                        int balanceAfter = computeTotalBalance(studentId, today) + 1;
                        saveTransaction(
                                student,
                                null,
                                session,
                                CreditBucket.MAKEUP,
                                CreditTransactionType.SESSION_REFUND,
                                1,
                                balanceAfter,
                                "Estorno de crédito de reposição",
                                actor
                        );
                        auditLogService.record(
                                AuditAction.SESSION_CREDIT_REFUNDED,
                                studentId,
                                null,
                                actor,
                                "sessionId=" + session.getId() + "; bucket=MAKEUP"
                        );
                    } else if (lastConsumed.getSessionPackage() != null) {
                        StudentSessionPackage pkg = packageRepository
                                .findById(lastConsumed.getSessionPackage().getId())
                                .orElse(null);
                        if (pkg != null && pkg.getStatus() != SessionPackageStatus.CANCELED) {
                            pkg.setRemainingCredits(Math.min(pkg.getTotalCredits(), pkg.getRemainingCredits() + 1));
                            if (pkg.getStatus() == SessionPackageStatus.EXHAUSTED) {
                                boolean expired = pkg.getExpiresAt() != null && pkg.getExpiresAt().isBefore(today);
                                pkg.setStatus(expired ? SessionPackageStatus.EXPIRED : SessionPackageStatus.ACTIVE);
                            }
                            packageRepository.save(pkg);

                            int balanceAfter = computeTotalBalance(studentId, today);
                            saveTransaction(
                                    student,
                                    pkg,
                                    session,
                                    CreditBucket.PACKAGE,
                                    CreditTransactionType.SESSION_REFUND,
                                    1,
                                    balanceAfter,
                                    "Estorno de aula no pacote " + pkg.getName(),
                                    actor
                            );
                            auditLogService.record(
                                    AuditAction.SESSION_CREDIT_REFUNDED,
                                    studentId,
                                    null,
                                    actor,
                                    "sessionId=" + session.getId()
                                            + "; bucket=PACKAGE; packageId=" + pkg.getId()
                            );
                        }
                    }
                }
            }
            return;
        }

        if (previousStatus == TrainingSessionStatus.SCHEDULED
                && newStatus == TrainingSessionStatus.CANCELED) {
            if (!hasActiveMakeupGrant && packageRepository.findConsumablePackages(studentId, today).isEmpty()) {
                int noticeHours = effectiveCancellationNoticeHours();
                Instant noticeDeadline = ZonedDateTime
                        .of(session.getSessionDate(), session.getStartTime(), zoneId)
                        .minusHours(noticeHours)
                        .toInstant();

                Instant effectiveNoticeInstant = clock.instant();
                List<StudentSessionRequest> requests = sessionRequestRepository
                        .findAllBySession_IdOrderByCreatedAtAsc(session.getId());
                if (!requests.isEmpty() && requests.getFirst().getCreatedAt() != null) {
                    Instant requestInstant = requests.getFirst().getCreatedAt();
                    if (requestInstant.isBefore(effectiveNoticeInstant)) {
                        effectiveNoticeInstant = requestInstant;
                    }
                }

                if (effectiveNoticeInstant.isBefore(noticeDeadline)) {
                    int balanceAfter = computeTotalBalance(studentId, today) + 1;
                    saveTransaction(
                            student,
                            null,
                            session,
                            CreditBucket.MAKEUP,
                            CreditTransactionType.MAKEUP_GRANTED,
                            1,
                            balanceAfter,
                            "Crédito de reposição — cancelamento avisado com "
                                    + noticeHours + "h+ de antecedência",
                            actor
                    );
                    auditLogService.record(
                            AuditAction.SESSION_MAKEUP_GRANTED,
                            studentId,
                            null,
                            actor,
                            "sessionId=" + session.getId()
                                    + "; noticeHours=" + noticeHours
                    );
                }
            }
            return;
        }

        if (previousStatus == TrainingSessionStatus.CANCELED
                && (newStatus == TrainingSessionStatus.SCHEDULED || newStatus == TrainingSessionStatus.MISSED)) {
            if (hasActiveMakeupGrant && transactionRepository.sumMakeupCredits(studentId) > 0) {
                int balanceAfter = Math.max(0, computeTotalBalance(studentId, today) - 1);
                saveTransaction(
                        student,
                        null,
                        session,
                        CreditBucket.MAKEUP,
                        CreditTransactionType.MAKEUP_REVERSED,
                        -1,
                        balanceAfter,
                        "Estorno de reposição — sessão reaberta",
                        actor
                );
            }
        }
    }

    private void expireStalePackages(UUID studentId, LocalDate today) {
        List<StudentSessionPackage> activePackages = packageRepository
                .findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE);
        for (StudentSessionPackage pkg : activePackages) {
            if (pkg.getExpiresAt() != null && pkg.getExpiresAt().isBefore(today)) {
                pkg.setStatus(SessionPackageStatus.EXPIRED);
                packageRepository.save(pkg);
            }
        }
    }

    private int computeTotalBalance(UUID studentId, LocalDate today) {
        int packageRemaining = packageRepository.findConsumablePackages(studentId, today).stream()
                .mapToInt(StudentSessionPackage::getRemainingCredits)
                .sum();
        int makeupRemaining = Math.max(0, transactionRepository.sumMakeupCredits(studentId));
        return packageRemaining + makeupRemaining;
    }

    private void saveTransaction(
            Student student,
            StudentSessionPackage sessionPackage,
            TrainingSession session,
            CreditBucket bucket,
            CreditTransactionType type,
            int delta,
            int balanceAfter,
            String reason,
            AuditActor actor
    ) {
        SessionCreditTransaction tx = new SessionCreditTransaction();
        tx.setStudent(student);
        tx.setSessionPackage(sessionPackage);
        tx.setSession(session);
        tx.setBucket(bucket);
        tx.setTransactionType(type);
        tx.setDelta(delta);
        tx.setBalanceAfter(balanceAfter);
        tx.setReason(reason);
        if (actor != null) {
            tx.setCreatedByUserId(actor.userId());
            tx.setCreatedByName(resolveActorDisplayName(actor));
        }
        transactionRepository.save(tx);
    }

    private static String resolveActorDisplayName(AuditActor actor) {
        if (actor.name() != null && !actor.name().isBlank()) {
            return actor.name().trim();
        }
        if (actor.email() != null && !actor.email().isBlank()) {
            return actor.email().trim();
        }
        return "Personal";
    }

    private static ZoneId resolveZoneId(String raw) {
        try {
            return (raw == null || raw.isBlank())
                    ? ZoneId.of("America/Sao_Paulo")
                    : ZoneId.of(raw.trim());
        } catch (RuntimeException ex) {
            return ZoneId.of("America/Sao_Paulo");
        }
    }
}
