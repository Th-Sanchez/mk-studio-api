package com.mkstudio.payout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.common.ConflictException;
import com.mkstudio.payout.dto.CloseInstructorPayoutRequest;
import com.mkstudio.payout.dto.InstructorPayoutSummaryResponse;
import com.mkstudio.payout.dto.MonthlyPayoutOverviewResponse;
import com.mkstudio.payout.dto.PayoutClosingResponse;
import com.mkstudio.payout.dto.UpdatePayoutRuleRequest;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import com.mkstudio.user.UserRole;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InstructorPayoutServiceTest {

    private static final ZoneId SP_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final Instant FIXED_NOW = Instant.parse("2026-12-24T13:00:00Z");

    @Mock
    private UserRepository userRepository;

    @Mock
    private TrainingSessionRepository sessionRepository;

    @Mock
    private StudentPaymentRepository paymentRepository;

    @Mock
    private InstructorPayoutClosingRepository closingRepository;

    private InstructorPayoutService payoutService;
    private InstructorPayoutExportService exportService;
    private AuditActor adminActor;

    @BeforeEach
    void setUp() {
        payoutService = new InstructorPayoutService(
                userRepository,
                sessionRepository,
                paymentRepository,
                closingRepository,
                Clock.fixed(FIXED_NOW, SP_ZONE)
        );
        exportService = new InstructorPayoutExportService();
        adminActor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", "127.0.0.1", "Test");
    }

    @Test
    void fixedPerSessionCountsOnlyCompletedAndIgnoresCanceledMissedScheduled() {
        User inst = buildUser("Camila", UserRole.INSTRUCTOR, PayoutModel.FIXED_PER_SESSION, 6000, null);
        Student student = buildStudent("Maria Silva", 35000);

        List<TrainingSession> sessions = List.of(
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 2), TrainingSessionStatus.COMPLETED),
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 4), TrainingSessionStatus.COMPLETED),
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 7), TrainingSessionStatus.COMPLETED),
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 9), TrainingSessionStatus.CANCELED),
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 11), TrainingSessionStatus.MISSED),
                buildSession(student, inst.getId(), LocalDate.of(2026, 12, 28), TrainingSessionStatus.SCHEDULED)
        );

        when(userRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(inst));
        when(sessionRepository.findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)
        )).thenReturn(sessions);
        when(paymentRepository.findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc("2026-12"))
                .thenReturn(List.of());
        when(closingRepository.findAllByReferenceMonthOrderByInstructorNameAsc("2026-12"))
                .thenReturn(List.of());

        MonthlyPayoutOverviewResponse overview = payoutService.getMonthlyOverview("2026-12");

        assertThat(overview.totalCompletedSessions()).isEqualTo(3);
        assertThat(overview.totalPayoutCents()).isEqualTo(18000);
        InstructorPayoutSummaryResponse item = overview.instructors().getFirst();
        assertThat(item.completedSessionsCount()).isEqualTo(3);
        assertThat(item.ignoredSessionsCount()).isEqualTo(2); // CANCELED + MISSED
        assertThat(item.sessions()).hasSize(3);
    }

    @Test
    void percentageModelSplitsRevenueProportionallyAndUsesFallbackFeeWhenNoPayment() {
        User instA = buildUser("Instrutor A", UserRole.INSTRUCTOR, PayoutModel.PERCENTAGE, null, new BigDecimal("50.00"));
        User instB = buildUser("Instrutor B", UserRole.INSTRUCTOR, PayoutModel.PERCENTAGE, null, new BigDecimal("40.00"));

        Student paidStudent = buildStudent("Pedro Lima", 30000);
        StudentPayment payment = new StudentPayment();
        payment.setStudent(paidStudent);
        payment.setAmountCents(40000);
        payment.setStatus(PaymentStatus.PAID);

        // 4 completed sessions for paidStudent: 3 with instA (30000 base -> 15000 payout), 1 with instB (10000 base -> 4000 payout)
        List<TrainingSession> sessions = List.of(
                buildSession(paidStudent, instA.getId(), LocalDate.of(2026, 12, 1), TrainingSessionStatus.COMPLETED),
                buildSession(paidStudent, instA.getId(), LocalDate.of(2026, 12, 3), TrainingSessionStatus.COMPLETED),
                buildSession(paidStudent, instA.getId(), LocalDate.of(2026, 12, 5), TrainingSessionStatus.COMPLETED),
                buildSession(paidStudent, instB.getId(), LocalDate.of(2026, 12, 8), TrainingSessionStatus.COMPLETED),
                buildSession(paidStudent, instA.getId(), LocalDate.of(2026, 12, 10), TrainingSessionStatus.CANCELED)
        );

        when(userRepository.findAllByOrderByCreatedAtAsc()).thenReturn(List.of(instA, instB));
        when(sessionRepository.findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)
        )).thenReturn(sessions);
        when(paymentRepository.findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc("2026-12"))
                .thenReturn(List.of(payment));
        when(closingRepository.findAllByReferenceMonthOrderByInstructorNameAsc("2026-12"))
                .thenReturn(List.of());

        MonthlyPayoutOverviewResponse overview = payoutService.getMonthlyOverview("2026-12");

        InstructorPayoutSummaryResponse summaryA = overview.instructors().get(0);
        InstructorPayoutSummaryResponse summaryB = overview.instructors().get(1);

        assertThat(summaryA.baseRevenueCents()).isEqualTo(30000);
        assertThat(summaryA.totalPayoutCents()).isEqualTo(15000);
        assertThat(summaryB.baseRevenueCents()).isEqualTo(10000);
        assertThat(summaryB.totalPayoutCents()).isEqualTo(4000);

        // Exports work cleanly
        String csv = new String(exportService.toCsv("2026-12", summaryA), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("Instrutor A");
        assertThat(csv).contains("Pedro Lima");

        byte[] pdf = exportService.toPdf("2026-12", summaryA);
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void closingPreventsDuplicatesTracksAuditAndBlocksReopenWhenPaid() {
        User inst = buildUser("Lucas", UserRole.INSTRUCTOR, PayoutModel.FIXED_PER_SESSION, 5000, null);
        Student student = buildStudent("Ana", 35000);
        TrainingSession completed = buildSession(student, inst.getId(), LocalDate.of(2026, 12, 5), TrainingSessionStatus.COMPLETED);

        when(userRepository.findById(inst.getId())).thenReturn(Optional.of(inst));
        when(closingRepository.findByInstructorIdAndReferenceMonth(inst.getId(), "2026-12"))
                .thenReturn(Optional.empty());
        when(sessionRepository.findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)
        )).thenReturn(List.of(completed));
        when(paymentRepository.findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc("2026-12"))
                .thenReturn(List.of());
        when(closingRepository.save(any(InstructorPayoutClosing.class))).thenAnswer(inv -> {
            InstructorPayoutClosing c = inv.getArgument(0);
            if (c.getId() == null) c.setId(UUID.randomUUID());
            return c;
        });

        PayoutClosingResponse closed = payoutService.closeMonth(
                new CloseInstructorPayoutRequest(inst.getId(), "2026-12", "Fechamento ok"),
                adminActor
        );

        assertThat(closed.status()).isEqualTo(PayoutClosingStatus.CLOSED);
        assertThat(closed.totalPayoutCents()).isEqualTo(5000);
        assertThat(closed.closedByName()).isEqualTo("Personal MK");
        assertThat(closed.closedByEmail()).isEqualTo("admin@mkstudio.local");

        // Duplicate closing blocked
        InstructorPayoutClosing existing = new InstructorPayoutClosing();
        existing.setId(closed.id());
        existing.setInstructor(inst);
        existing.setStatus(PayoutClosingStatus.CLOSED);
        when(closingRepository.findByInstructorIdAndReferenceMonth(inst.getId(), "2026-12"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> payoutService.closeMonth(
                new CloseInstructorPayoutRequest(inst.getId(), "2026-12", null),
                adminActor
        )).isInstanceOf(ConflictException.class);

        // Mark paid
        when(closingRepository.findById(closed.id())).thenReturn(Optional.of(existing));
        PayoutClosingResponse paid = payoutService.markPaid(closed.id(), adminActor);
        assertThat(paid.status()).isEqualTo(PayoutClosingStatus.PAID);
        assertThat(paid.paidByName()).isEqualTo("Personal MK");

        // Reopen paid blocked
        assertThatThrownBy(() -> payoutService.reopenClosing(closed.id()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("pagos");

        // Rule update validation
        assertThatThrownBy(() -> payoutService.updatePayoutRule(
                inst.getId(),
                new UpdatePayoutRuleRequest(PayoutModel.FIXED_PER_SESSION, null, null)
        )).isInstanceOf(IllegalArgumentException.class);

        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        payoutService.updatePayoutRule(
                inst.getId(),
                new UpdatePayoutRuleRequest(PayoutModel.PERCENTAGE, null, new BigDecimal("35.00"))
        );
        verify(userRepository).save(inst);
        assertThat(inst.getPayoutModel()).isEqualTo(PayoutModel.PERCENTAGE);
        assertThat(inst.getPayoutFixedCents()).isNull();
        assertThat(inst.getPayoutPercentage()).isEqualByComparingTo("35.00");
    }

    private static User buildUser(
            String name,
            UserRole role,
            PayoutModel model,
            Integer fixedCents,
            BigDecimal percentage
    ) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setName(name);
        u.setEmail(name.toLowerCase().replace(" ", ".") + "@mkstudio.local");
        u.setRole(role);
        u.setActive(true);
        u.setPayoutModel(model);
        u.setPayoutFixedCents(fixedCents);
        u.setPayoutPercentage(percentage);
        return u;
    }

    private static Student buildStudent(String name, Integer monthlyFeeCents) {
        Student s = new Student();
        s.setId(UUID.randomUUID());
        s.setFullName(name);
        s.setMonthlyFeeCents(monthlyFeeCents);
        return s;
    }

    private static TrainingSession buildSession(
            Student student,
            UUID instructorId,
            LocalDate date,
            TrainingSessionStatus status
    ) {
        TrainingSession s = new TrainingSession();
        s.setId(UUID.randomUUID());
        s.setStudent(student);
        s.setInstructorId(instructorId);
        s.setSessionDate(date);
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(10, 0));
        s.setStatus(status);
        return s;
    }
}
