package com.mkstudio.reminder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.reminder.dto.ReminderRunSummaryResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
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
class ReminderServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private TrainingSessionRepository trainingSessionRepository;

    @Mock
    private StudentPaymentRepository paymentRepository;

    @Mock
    private ReminderDispatchRepository dispatchRepository;

    @Mock
    private ReminderChannelSender channelSender;

    private ReminderService service;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC);
        today = LocalDate.of(2026, 12, 24);
        service = new ReminderService(
                studentRepository,
                trainingSessionRepository,
                paymentRepository,
                dispatchRepository,
                channelSender,
                fixedClock,
                "America/Sao_Paulo",
                1,
                2,
                3,
                14
        );
    }

    @Test
    void runsSessionPaymentAndChurnRemindersRespectingOptOutAndIsolatingFailures() {
        Student optIn = student(UUID.randomUUID(), "Maria Silva", "11987654321", true);
        Student optOut = student(UUID.randomUUID(), "João OptOut", "11988887777", false);
        Student failing = student(UUID.randomUUID(), "Carla Erro", "11977776666", true);

        TrainingSession s1 = session(optIn, today.plusDays(1), LocalTime.of(10, 0));
        TrainingSession s2 = session(optOut, today.plusDays(1), LocalTime.of(11, 0));
        when(trainingSessionRepository.findAllBySessionDateAndStatusOrderByStartTimeAsc(
                today.plusDays(1), TrainingSessionStatus.SCHEDULED))
                .thenReturn(List.of(s1, s2));

        StudentPayment dueD2 = payment(optIn, "Mensalidade 12/2026", 45000, today.plusDays(2));
        StudentPayment overdueD3 = payment(failing, "Mensalidade 12/2026", 38000, today.minusDays(3));
        when(paymentRepository.findAllByDueDateAndStatusOrderByCreatedAtAsc(today.plusDays(2), PaymentStatus.PENDING))
                .thenReturn(List.of(dueD2));
        when(paymentRepository.findAllByDueDateAndStatusOrderByCreatedAtAsc(today.minusDays(3), PaymentStatus.PENDING))
                .thenReturn(List.of(overdueD3));

        when(studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE))
                .thenReturn(List.of(optIn));
        when(trainingSessionRepository.findLatestCompletedSessionDateByStudentIds(List.of(optIn.getId())))
                .thenReturn(List.<Object[]>of(new Object[]{optIn.getId(), today.minusDays(20)}));
        when(trainingSessionRepository.findStudentIdsWithUpcomingSessions(List.of(optIn.getId()), today))
                .thenReturn(List.of());
        when(studentRepository.findById(optIn.getId())).thenReturn(Optional.of(optIn));

        when(dispatchRepository.existsByIdempotencyKey(anyString())).thenReturn(false);
        when(channelSender.sendToStudent(eq(optIn), any(), anyString(), anyString()))
                .thenReturn(new ReminderChannelSender.DispatchResult(ReminderChannel.WHATSAPP, optIn.getPhone()));
        when(channelSender.sendToStudent(eq(failing), any(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("timeout provider"));
        when(channelSender.sendInternalChurnAlert(eq(optIn), anyString()))
                .thenReturn(new ReminderChannelSender.DispatchResult(ReminderChannel.INTERNAL, "estúdio"));

        ReminderRunSummaryResponse summary = service.runReminders(false);

        assertThat(summary.dryRun()).isFalse();
        assertThat(summary.sentCount()).isEqualTo(3);
        assertThat(summary.skippedOptOutCount()).isEqualTo(1);
        assertThat(summary.failedCount()).isEqualTo(1);
        assertThat(summary.churnRiskCount()).isEqualTo(1);

        verify(channelSender, never()).sendToStudent(eq(optOut), any(), anyString(), anyString());

        ArgumentCaptor<ReminderDispatch> captor = ArgumentCaptor.forClass(ReminderDispatch.class);
        verify(dispatchRepository, times(5)).save(captor.capture());
        assertThat(captor.getAllValues())
                .anyMatch(d -> d.getStatus() == ReminderDispatchStatus.SKIPPED_OPT_OUT
                        && d.getStudent().getId().equals(optOut.getId()))
                .anyMatch(d -> d.getStatus() == ReminderDispatchStatus.FAILED
                        && "timeout provider".equals(d.getErrorMessage()))
                .anyMatch(d -> d.getReminderType() == ReminderType.CHURN_RISK_ALERT
                        && d.getStatus() == ReminderDispatchStatus.SENT);
    }

    @Test
    void enforcesIdempotencyAndSupportsDryRunWithoutSideEffects() {
        Student student = student(UUID.randomUUID(), "Ana Dias", "11911112222", true);
        TrainingSession session = session(student, today.plusDays(1), LocalTime.of(9, 0));

        when(trainingSessionRepository.findAllBySessionDateAndStatusOrderByStartTimeAsc(
                today.plusDays(1), TrainingSessionStatus.SCHEDULED))
                .thenReturn(List.of(session));
        when(paymentRepository.findAllByDueDateAndStatusOrderByCreatedAtAsc(any(), any()))
                .thenReturn(List.of());
        when(studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE))
                .thenReturn(List.of());

        // Dry run
        when(dispatchRepository.existsByIdempotencyKey(anyString())).thenReturn(false);
        ReminderRunSummaryResponse dryRun = service.runReminders(true);
        assertThat(dryRun.dryRun()).isTrue();
        assertThat(dryRun.sentCount()).isEqualTo(1);
        verify(dispatchRepository, never()).save(any());
        verify(channelSender, never()).sendToStudent(any(), any(), anyString(), anyString());

        // Duplicate run
        when(dispatchRepository.existsByIdempotencyKey(anyString())).thenReturn(true);
        ReminderRunSummaryResponse duplicate = service.runReminders(false);
        assertThat(duplicate.sentCount()).isZero();
        assertThat(duplicate.skippedDuplicateCount()).isEqualTo(1);
        verify(dispatchRepository, never()).save(any());
    }

    private static Student student(UUID id, String name, String phone, boolean optIn) {
        Student s = new Student();
        s.setId(id);
        s.setFullName(name);
        s.setPhone(phone);
        s.setStatus(StudentStatus.ACTIVE);
        s.setCommunicationsOptIn(optIn);
        return s;
    }

    private static TrainingSession session(Student student, LocalDate date, LocalTime start) {
        TrainingSession s = new TrainingSession();
        s.setId(UUID.randomUUID());
        s.setStudent(student);
        s.setSessionDate(date);
        s.setStartTime(start);
        s.setEndTime(start.plusHours(1));
        s.setStatus(TrainingSessionStatus.SCHEDULED);
        return s;
    }

    private static StudentPayment payment(Student student, String desc, int amountCents, LocalDate dueDate) {
        StudentPayment p = new StudentPayment();
        p.setId(UUID.randomUUID());
        p.setStudent(student);
        p.setDescription(desc);
        p.setAmountCents(amountCents);
        p.setDueDate(dueDate);
        p.setStatus(PaymentStatus.PENDING);
        return p;
    }
}
