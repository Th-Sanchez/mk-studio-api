package com.mkstudio.credits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.credits.dto.AdjustCreditsRequest;
import com.mkstudio.credits.dto.CreateSessionPackageRequest;
import com.mkstudio.credits.dto.SessionPackageResponse;
import com.mkstudio.credits.dto.StudentCreditsSummaryResponse;
import com.mkstudio.portal.StudentSessionRequest;
import com.mkstudio.portal.StudentSessionRequestRepository;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SessionCreditServiceTest {

    private static final ZoneId SP_ZONE = ZoneId.of("America/Sao_Paulo");
    // 2026-12-24 10:00 America/Sao_Paulo == 13:00Z
    private static final Instant FIXED_NOW = Instant.parse("2026-12-24T13:00:00Z");

    @Mock
    private StudentSessionPackageRepository packageRepository;

    @Mock
    private SessionCreditTransactionRepository transactionRepository;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private StudentSessionRequestRepository sessionRequestRepository;

    @Mock
    private AuditLogService auditLogService;

    private SessionCreditService service;
    private AuditActor actor;

    @BeforeEach
    void setUp() {
        service = new SessionCreditService(
                packageRepository,
                transactionRepository,
                studentRepository,
                sessionRequestRepository,
                auditLogService,
                12,
                "America/Sao_Paulo",
                Clock.fixed(FIXED_NOW, SP_ZONE)
        );
        actor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", "127.0.0.1", "Test");
    }

    @Test
    void createPackagePersistsPurchaseTransactionAndAudits() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudent(studentId);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(packageRepository.findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE))
                .thenReturn(List.of());
        when(packageRepository.save(any(StudentSessionPackage.class))).thenAnswer(inv -> {
            StudentSessionPackage pkg = inv.getArgument(0);
            if (pkg.getId() == null) pkg.setId(UUID.randomUUID());
            return pkg;
        });
        when(packageRepository.findConsumablePackages(eq(studentId), any(LocalDate.class)))
                .thenAnswer(inv -> {
                    StudentSessionPackage p = new StudentSessionPackage();
                    p.setRemainingCredits(10);
                    return List.of(p);
                });
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(0);

        SessionPackageResponse created = service.createPackage(
                studentId,
                new CreateSessionPackageRequest("Pacote 10 aulas", 10, 120000, LocalDate.of(2027, 2, 28), "Promo"),
                actor
        );

        assertThat(created.name()).isEqualTo("Pacote 10 aulas");
        assertThat(created.totalCredits()).isEqualTo(10);
        assertThat(created.remainingCredits()).isEqualTo(10);
        assertThat(created.status()).isEqualTo(SessionPackageStatus.ACTIVE);

        ArgumentCaptor<SessionCreditTransaction> txCaptor = ArgumentCaptor.forClass(SessionCreditTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getTransactionType()).isEqualTo(CreditTransactionType.PACKAGE_PURCHASE);
        assertThat(txCaptor.getValue().getBucket()).isEqualTo(CreditBucket.PACKAGE);
        assertThat(txCaptor.getValue().getDelta()).isEqualTo(10);
        assertThat(txCaptor.getValue().getBalanceAfter()).isEqualTo(10);

        verify(auditLogService).record(
                eq(AuditAction.SESSION_PACKAGE_CREATED), eq(studentId), eq(null), eq(actor), any()
        );
    }

    @Test
    void completingSessionConsumesMakeupFirstAndThenOldestExpiringPackage() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudent(studentId);
        TrainingSession session1 = buildSession(student, LocalDate.of(2026, 12, 24), LocalTime.of(15, 0));

        // 1) Student has makeup credit -> consumes makeup first
        when(packageRepository.findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE))
                .thenReturn(List.of());
        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(session1.getId()))
                .thenReturn(List.of());
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(1);

        service.handleAttendanceTransition(session1, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.COMPLETED, actor);

        ArgumentCaptor<SessionCreditTransaction> txCaptor = ArgumentCaptor.forClass(SessionCreditTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getBucket()).isEqualTo(CreditBucket.MAKEUP);
        assertThat(txCaptor.getValue().getTransactionType()).isEqualTo(CreditTransactionType.SESSION_CONSUMED);
        assertThat(txCaptor.getValue().getDelta()).isEqualTo(-1);

        // 2) Student has no makeup credit, has package with 1 remaining -> exhausts package
        TrainingSession session2 = buildSession(student, LocalDate.of(2026, 12, 25), LocalTime.of(15, 0));
        StudentSessionPackage pkg = new StudentSessionPackage();
        pkg.setId(UUID.randomUUID());
        pkg.setStudent(student);
        pkg.setName("Pacote 4 aulas");
        pkg.setTotalCredits(4);
        pkg.setRemainingCredits(1);
        pkg.setStatus(SessionPackageStatus.ACTIVE);

        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(session2.getId()))
                .thenReturn(List.of());
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(0);
        when(packageRepository.findConsumablePackages(eq(studentId), any(LocalDate.class)))
                .thenReturn(List.of(pkg));

        service.handleAttendanceTransition(session2, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.COMPLETED, actor);

        assertThat(pkg.getRemainingCredits()).isZero();
        assertThat(pkg.getStatus()).isEqualTo(SessionPackageStatus.EXHAUSTED);
        verify(packageRepository).save(pkg);
        verify(auditLogService, atLeastOnce()).record(
                eq(AuditAction.SESSION_CREDIT_CONSUMED), eq(studentId), eq(null), eq(actor), any()
        );
    }

    @Test
    void revertingCompletedSessionRefundsPackageAndReactivatesExhaustedStatus() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudent(studentId);
        TrainingSession session = buildSession(student, LocalDate.of(2026, 12, 24), LocalTime.of(15, 0));

        StudentSessionPackage pkg = new StudentSessionPackage();
        pkg.setId(UUID.randomUUID());
        pkg.setStudent(student);
        pkg.setName("Pacote 4 aulas");
        pkg.setTotalCredits(4);
        pkg.setRemainingCredits(0);
        pkg.setStatus(SessionPackageStatus.EXHAUSTED);

        SessionCreditTransaction consumedTx = new SessionCreditTransaction();
        consumedTx.setBucket(CreditBucket.PACKAGE);
        consumedTx.setTransactionType(CreditTransactionType.SESSION_CONSUMED);
        consumedTx.setSessionPackage(pkg);
        consumedTx.setDelta(-1);

        when(packageRepository.findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE))
                .thenReturn(List.of());
        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(session.getId()))
                .thenReturn(List.of(consumedTx));
        when(packageRepository.findById(pkg.getId())).thenReturn(Optional.of(pkg));
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(0);

        service.handleAttendanceTransition(session, TrainingSessionStatus.COMPLETED, TrainingSessionStatus.SCHEDULED, actor);

        assertThat(pkg.getRemainingCredits()).isEqualTo(1);
        assertThat(pkg.getStatus()).isEqualTo(SessionPackageStatus.ACTIVE);

        ArgumentCaptor<SessionCreditTransaction> txCaptor = ArgumentCaptor.forClass(SessionCreditTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getTransactionType()).isEqualTo(CreditTransactionType.SESSION_REFUND);
        assertThat(txCaptor.getValue().getDelta()).isEqualTo(1);
        verify(auditLogService).record(
                eq(AuditAction.SESSION_CREDIT_REFUNDED), eq(studentId), eq(null), eq(actor), any()
        );
    }

    @Test
    void cancellationRespectsNoticeWindowAndPriorPortalRequestAndSkipsPackageStudents() throws Exception {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudent(studentId);
        // Session on 2026-12-25 10:00 SP -> deadline is 2026-12-24 22:00 SP (FIXED_NOW is 10:00 SP -> eligible!)
        TrainingSession eligibleSession = buildSession(student, LocalDate.of(2026, 12, 25), LocalTime.of(10, 0));

        when(packageRepository.findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE))
                .thenReturn(List.of());
        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(eligibleSession.getId()))
                .thenReturn(List.of());
        when(packageRepository.findConsumablePackages(eq(studentId), any(LocalDate.class)))
                .thenReturn(List.of());
        when(sessionRequestRepository.findAllBySession_IdOrderByCreatedAtAsc(eligibleSession.getId()))
                .thenReturn(List.of());
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(0);

        service.handleAttendanceTransition(eligibleSession, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.CANCELED, actor);

        ArgumentCaptor<SessionCreditTransaction> txCaptor = ArgumentCaptor.forClass(SessionCreditTransaction.class);
        verify(transactionRepository).save(txCaptor.capture());
        assertThat(txCaptor.getValue().getTransactionType()).isEqualTo(CreditTransactionType.MAKEUP_GRANTED);
        assertThat(txCaptor.getValue().getDelta()).isEqualTo(1);
        verify(auditLogService).record(
                eq(AuditAction.SESSION_MAKEUP_GRANTED), eq(studentId), eq(null), eq(actor), any()
        );

        // Late cancellation (session at 2026-12-24 14:00 SP, only 4h ahead) without request -> no makeup granted
        TrainingSession lateSession = buildSession(student, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0));
        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(lateSession.getId()))
                .thenReturn(List.of());
        when(sessionRequestRepository.findAllBySession_IdOrderByCreatedAtAsc(lateSession.getId()))
                .thenReturn(List.of());

        service.handleAttendanceTransition(lateSession, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.CANCELED, actor);
        // Still only 1 save (from eligibleSession)
        verify(transactionRepository).save(any());

        // Late admin cancellation WITH prior portal request made 20h before session -> eligible!
        TrainingSession requestedSession = buildSession(student, LocalDate.of(2026, 12, 24), LocalTime.of(14, 0));
        StudentSessionRequest priorRequest = new StudentSessionRequest();
        Field createdAtField = StudentSessionRequest.class.getDeclaredField("createdAt");
        createdAtField.setAccessible(true);
        createdAtField.set(priorRequest, Instant.parse("2026-12-23T20:00:00Z")); // 17h SP day before -> 21h before

        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(requestedSession.getId()))
                .thenReturn(List.of());
        when(sessionRequestRepository.findAllBySession_IdOrderByCreatedAtAsc(requestedSession.getId()))
                .thenReturn(List.of(priorRequest));

        service.handleAttendanceTransition(requestedSession, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.CANCELED, actor);
        verify(transactionRepository, org.mockito.Mockito.times(2)).save(any());

        // Package student canceling early -> does NOT grant extra makeup credit (package credit remains intact)
        TrainingSession pkgSession = buildSession(student, LocalDate.of(2026, 12, 26), LocalTime.of(10, 0));
        StudentSessionPackage activePkg = new StudentSessionPackage();
        activePkg.setRemainingCredits(5);
        when(transactionRepository.findAllBySessionIdOrderByCreatedAtAsc(pkgSession.getId()))
                .thenReturn(List.of());
        when(packageRepository.findConsumablePackages(eq(studentId), any(LocalDate.class)))
                .thenReturn(List.of(activePkg));

        service.handleAttendanceTransition(pkgSession, TrainingSessionStatus.SCHEDULED, TrainingSessionStatus.CANCELED, actor);
        verify(transactionRepository, org.mockito.Mockito.times(2)).save(any());
    }

    @Test
    void cancelPackageAndManualAdjustmentValidateRules() {
        UUID studentId = UUID.randomUUID();
        UUID pkgId = UUID.randomUUID();
        Student student = buildStudent(studentId);
        StudentSessionPackage pkg = new StudentSessionPackage();
        pkg.setId(pkgId);
        pkg.setStudent(student);
        pkg.setName("Pacote 8 aulas");
        pkg.setTotalCredits(8);
        pkg.setRemainingCredits(3);
        pkg.setStatus(SessionPackageStatus.ACTIVE);

        when(packageRepository.findByIdAndStudentId(pkgId, studentId)).thenReturn(Optional.of(pkg));
        when(packageRepository.save(any(StudentSessionPackage.class))).thenAnswer(inv -> inv.getArgument(0));
        when(packageRepository.findConsumablePackages(eq(studentId), any(LocalDate.class))).thenReturn(List.of());
        when(transactionRepository.sumMakeupCredits(studentId)).thenReturn(0);

        SessionPackageResponse canceled = service.cancelPackage(studentId, pkgId, actor);
        assertThat(canceled.status()).isEqualTo(SessionPackageStatus.CANCELED);
        assertThat(canceled.remainingCredits()).isZero();
        verify(auditLogService).record(
                eq(AuditAction.SESSION_PACKAGE_CANCELED), eq(studentId), eq(null), eq(actor), any()
        );

        // Negative makeup adjustment blocked
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(packageRepository.findAllByStudentIdAndStatus(studentId, SessionPackageStatus.ACTIVE))
                .thenReturn(List.of());
        assertThatThrownBy(() -> service.adjustMakeupCredits(
                studentId,
                new AdjustCreditsRequest(-1, "Debito indevido"),
                actor
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("negativo");

        // Zero delta blocked
        assertThatThrownBy(() -> service.adjustMakeupCredits(
                studentId,
                new AdjustCreditsRequest(0, "Zero"),
                actor
        )).isInstanceOf(IllegalArgumentException.class);

        // Positive manual adjustment succeeds
        when(studentRepository.existsById(studentId)).thenReturn(true);
        when(packageRepository.findAllByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(List.of(pkg));
        when(transactionRepository.findTop50ByStudentIdOrderByCreatedAtDesc(studentId)).thenReturn(List.of());
        StudentCreditsSummaryResponse summary = service.adjustMakeupCredits(
                studentId,
                new AdjustCreditsRequest(2, "Cortesia do estúdio"),
                actor
        );
        assertThat(summary).isNotNull();
        verify(auditLogService).record(
                eq(AuditAction.SESSION_CREDIT_ADJUSTED), eq(studentId), eq(null), eq(actor), any()
        );
        verify(transactionRepository, never()).delete(any());
    }

    private static Student buildStudent(UUID id) {
        Student s = new Student();
        s.setId(id);
        s.setFullName("Maria Silva");
        s.setPhone("11987654321");
        return s;
    }

    private static TrainingSession buildSession(Student student, LocalDate date, LocalTime start) {
        TrainingSession s = new TrainingSession();
        s.setId(UUID.randomUUID());
        s.setStudent(student);
        s.setSessionDate(date);
        s.setStartTime(start);
        s.setEndTime(start.plusHours(1));
        s.setStatus(TrainingSessionStatus.SCHEDULED);
        return s;
    }
}
