package com.mkstudio.reminder;

import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.reminder.dto.ChurnRiskStudentResponse;
import com.mkstudio.reminder.dto.ReminderDispatchResponse;
import com.mkstudio.reminder.dto.ReminderRunSummaryResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import com.mkstudio.student.dto.PagedResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReminderService {

    private final StudentRepository studentRepository;
    private final TrainingSessionRepository trainingSessionRepository;
    private final StudentPaymentRepository paymentRepository;
    private final ReminderDispatchRepository dispatchRepository;
    private final ReminderChannelSender channelSender;
    private final Clock clock;
    private final ZoneId zoneId;
    private final int sessionDaysBefore;
    private final int paymentDueDaysBefore;
    private final int paymentOverdueDaysAfter;
    private final int churnInactivityDays;

    @Autowired
    public ReminderService(
            StudentRepository studentRepository,
            TrainingSessionRepository trainingSessionRepository,
            StudentPaymentRepository paymentRepository,
            ReminderDispatchRepository dispatchRepository,
            ReminderChannelSender channelSender,
            @Value("${app.reminders.timezone:America/Sao_Paulo}") String timezone,
            @Value("${app.reminders.session-days-before:1}") int sessionDaysBefore,
            @Value("${app.reminders.payment-due-days-before:2}") int paymentDueDaysBefore,
            @Value("${app.reminders.payment-overdue-days-after:3}") int paymentOverdueDaysAfter,
            @Value("${app.reminders.churn-inactivity-days:14}") int churnInactivityDays
    ) {
        this(
                studentRepository,
                trainingSessionRepository,
                paymentRepository,
                dispatchRepository,
                channelSender,
                Clock.systemUTC(),
                timezone,
                sessionDaysBefore,
                paymentDueDaysBefore,
                paymentOverdueDaysAfter,
                churnInactivityDays
        );
    }

    ReminderService(
            StudentRepository studentRepository,
            TrainingSessionRepository trainingSessionRepository,
            StudentPaymentRepository paymentRepository,
            ReminderDispatchRepository dispatchRepository,
            ReminderChannelSender channelSender,
            Clock clock,
            String timezone,
            int sessionDaysBefore,
            int paymentDueDaysBefore,
            int paymentOverdueDaysAfter,
            int churnInactivityDays
    ) {
        this.studentRepository = studentRepository;
        this.trainingSessionRepository = trainingSessionRepository;
        this.paymentRepository = paymentRepository;
        this.dispatchRepository = dispatchRepository;
        this.channelSender = channelSender;
        this.clock = clock;
        this.zoneId = resolveZoneId(timezone);
        this.sessionDaysBefore = Math.max(0, sessionDaysBefore);
        this.paymentDueDaysBefore = Math.max(0, paymentDueDaysBefore);
        this.paymentOverdueDaysAfter = Math.max(0, paymentOverdueDaysAfter);
        this.churnInactivityDays = Math.max(1, churnInactivityDays);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ReminderDispatchResponse> listDispatches(
            ReminderType type,
            ReminderDispatchStatus status,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "dispatchedAt"));
        Page<ReminderDispatchResponse> mapped = dispatchRepository
                .search(type, status, pageable)
                .map(ReminderDispatchResponse::from);
        return PagedResponse.from(mapped);
    }

    @Transactional(readOnly = true)
    public List<ChurnRiskStudentResponse> listChurnRiskStudents(Integer inactivityDaysOverride) {
        int thresholdDays = (inactivityDaysOverride != null && inactivityDaysOverride > 0)
                ? inactivityDaysOverride
                : churnInactivityDays;
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        List<Student> activeStudents = studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE);
        if (activeStudents.isEmpty()) {
            return List.of();
        }

        List<UUID> studentIds = activeStudents.stream().map(Student::getId).toList();
        Map<UUID, LocalDate> lastCompletedByStudent = new HashMap<>();
        for (Object[] row : trainingSessionRepository.findLatestCompletedSessionDateByStudentIds(studentIds)) {
            if (row[0] instanceof UUID studentId && row[1] instanceof LocalDate date) {
                lastCompletedByStudent.put(studentId, date);
            }
        }
        Set<UUID> withUpcoming = new HashSet<>(
                trainingSessionRepository.findStudentIdsWithUpcomingSessions(studentIds, today)
        );

        List<ChurnRiskStudentResponse> result = new ArrayList<>();
        for (Student student : activeStudents) {
            LocalDate lastCompleted = lastCompletedByStudent.get(student.getId());
            LocalDate baseline = lastCompleted != null
                    ? lastCompleted
                    : (student.getCreatedAt() != null ? student.getCreatedAt().atZone(zoneId).toLocalDate() : today);
            long daysWithout = Math.max(0, ChronoUnit.DAYS.between(baseline, today));
            if (daysWithout >= thresholdDays) {
                result.add(new ChurnRiskStudentResponse(
                        student.getId(),
                        student.getFullName(),
                        student.getPhone(),
                        lastCompleted,
                        daysWithout,
                        withUpcoming.contains(student.getId()),
                        student.isCommunicationsOptIn()
                ));
            }
        }

        result.sort(Comparator.comparingLong(ChurnRiskStudentResponse::daysWithoutAttendance).reversed()
                .thenComparing(ChurnRiskStudentResponse::fullName));
        return result;
    }

    @Transactional
    public ReminderRunSummaryResponse runReminders(boolean dryRun) {
        LocalDate today = LocalDate.now(clock.withZone(zoneId));
        RunCounters counters = new RunCounters();

        processSessionReminders(today, dryRun, counters);
        processPaymentReminders(today, ReminderType.PAYMENT_DUE_D2, today.plusDays(paymentDueDaysBefore), dryRun, counters);
        processPaymentReminders(today, ReminderType.PAYMENT_OVERDUE_D3, today.minusDays(paymentOverdueDaysAfter), dryRun, counters);

        List<ChurnRiskStudentResponse> churnRisk = listChurnRiskStudents(churnInactivityDays);
        counters.churnRiskCount = churnRisk.size();
        processChurnRiskAlerts(today, churnRisk, dryRun, counters);

        return new ReminderRunSummaryResponse(
                dryRun,
                today,
                counters.sent,
                counters.skippedOptOut,
                counters.skippedDuplicate,
                counters.failed,
                counters.churnRiskCount
        );
    }

    private void processSessionReminders(LocalDate today, boolean dryRun, RunCounters counters) {
        LocalDate targetDate = today.plusDays(sessionDaysBefore);
        List<TrainingSession> sessions = trainingSessionRepository
                .findAllBySessionDateAndStatusOrderByStartTimeAsc(targetDate, TrainingSessionStatus.SCHEDULED);

        for (TrainingSession session : sessions) {
            Student student = session.getStudent();
            if (student.getStatus() == StudentStatus.INACTIVE) {
                continue;
            }
            String key = "SESSION_D1:" + session.getId() + ":" + session.getSessionDate();
            String message = "Olá " + firstName(student.getFullName())
                    + "! Lembrete da sua sessão no MK STUDIO em " + formatBrDate(session.getSessionDate())
                    + " às " + session.getStartTime().toString().substring(0, 5) + ".";
            dispatchStudentReminder(
                    student,
                    ReminderType.SESSION_D1,
                    today,
                    session.getId(),
                    key,
                    "MK STUDIO — Lembrete de sessão",
                    message,
                    dryRun,
                    counters
            );
        }
    }

    private void processPaymentReminders(
            LocalDate today,
            ReminderType type,
            LocalDate targetDueDate,
            boolean dryRun,
            RunCounters counters
    ) {
        List<StudentPayment> payments = paymentRepository
                .findAllByDueDateAndStatusOrderByCreatedAtAsc(targetDueDate, PaymentStatus.PENDING);

        for (StudentPayment payment : payments) {
            Student student = payment.getStudent();
            if (student.getStatus() == StudentStatus.INACTIVE) {
                continue;
            }
            String key = type.name() + ":" + payment.getId() + ":" + payment.getDueDate();
            String amountStr = String.format(Locale.forLanguageTag("pt-BR"), "R$ %.2f", payment.getAmountCents() / 100.0);
            String message = type == ReminderType.PAYMENT_DUE_D2
                    ? "Olá " + firstName(student.getFullName())
                            + "! Sua mensalidade (" + payment.getDescription() + " — " + amountStr
                            + ") vence em " + formatBrDate(payment.getDueDate())
                            + ". Pague via Pix pelo Portal do Aluno MK STUDIO."
                    : "Olá " + firstName(student.getFullName())
                            + "! Identificamos a mensalidade (" + payment.getDescription() + " — " + amountStr
                            + ") em atraso desde " + formatBrDate(payment.getDueDate())
                            + ". Você pode regularizar via Pix pelo Portal do Aluno MK STUDIO.";
            String subject = type == ReminderType.PAYMENT_DUE_D2
                    ? "MK STUDIO — Lembrete de vencimento Pix"
                    : "MK STUDIO — Mensalidade Pix em atraso";

            dispatchStudentReminder(
                    student,
                    type,
                    today,
                    payment.getId(),
                    key,
                    subject,
                    message,
                    dryRun,
                    counters
            );
        }
    }

    private void processChurnRiskAlerts(
            LocalDate today,
            List<ChurnRiskStudentResponse> churnRisk,
            boolean dryRun,
            RunCounters counters
    ) {
        WeekFields wf = WeekFields.ISO;
        String isoWeek = today.get(wf.weekBasedYear()) + "-W" + String.format("%02d", today.get(wf.weekOfWeekBasedYear()));

        for (ChurnRiskStudentResponse item : churnRisk) {
            if (item.hasUpcomingSession()) {
                continue;
            }
            String key = "CHURN_RISK_ALERT:" + item.studentId() + ":" + isoWeek;
            if (dispatchRepository.existsByIdempotencyKey(key)) {
                counters.skippedDuplicate++;
                continue;
            }
            if (dryRun) {
                counters.sent++;
                continue;
            }

            Student student = studentRepository.findById(item.studentId()).orElse(null);
            if (student == null) {
                continue;
            }

            String message = "MK STUDIO — Risco de evasão: " + item.fullName()
                    + " está há " + item.daysWithoutAttendance()
                    + " dias sem presença e sem sessão futura agendada.";
            try {
                ReminderChannelSender.DispatchResult result = channelSender.sendInternalChurnAlert(student, message);
                saveDispatch(
                        student,
                        ReminderType.CHURN_RISK_ALERT,
                        result.channel(),
                        result.recipient(),
                        today,
                        student.getId(),
                        key,
                        ReminderDispatchStatus.SENT,
                        message,
                        null
                );
                counters.sent++;
            } catch (RuntimeException ex) {
                saveDispatch(
                        student,
                        ReminderType.CHURN_RISK_ALERT,
                        ReminderChannel.INTERNAL,
                        "estúdio",
                        today,
                        student.getId(),
                        key,
                        ReminderDispatchStatus.FAILED,
                        message,
                        ex.getMessage()
                );
                counters.failed++;
            }
        }
    }

    private void dispatchStudentReminder(
            Student student,
            ReminderType type,
            LocalDate referenceDate,
            UUID referenceEntityId,
            String idempotencyKey,
            String subject,
            String message,
            boolean dryRun,
            RunCounters counters
    ) {
        if (dispatchRepository.existsByIdempotencyKey(idempotencyKey)) {
            counters.skippedDuplicate++;
            return;
        }

        if (!student.isCommunicationsOptIn()) {
            if (!dryRun) {
                saveDispatch(
                        student,
                        type,
                        ReminderChannel.WHATSAPP,
                        student.getPhone() != null ? student.getPhone() : "sem-contato",
                        referenceDate,
                        referenceEntityId,
                        idempotencyKey,
                        ReminderDispatchStatus.SKIPPED_OPT_OUT,
                        message,
                        "Aluno optou por não receber lembretes automáticos (LGPD)."
                );
            }
            counters.skippedOptOut++;
            return;
        }

        if (dryRun) {
            counters.sent++;
            return;
        }

        try {
            ReminderChannelSender.DispatchResult result = channelSender.sendToStudent(student, type, subject, message);
            saveDispatch(
                    student,
                    type,
                    result.channel(),
                    result.recipient(),
                    referenceDate,
                    referenceEntityId,
                    idempotencyKey,
                    ReminderDispatchStatus.SENT,
                    message,
                    null
            );
            counters.sent++;
        } catch (RuntimeException ex) {
            saveDispatch(
                    student,
                    type,
                    ReminderChannel.WHATSAPP,
                    student.getPhone() != null ? student.getPhone() : "sem-contato",
                    referenceDate,
                    referenceEntityId,
                    idempotencyKey,
                    ReminderDispatchStatus.FAILED,
                    message,
                    ex.getMessage()
            );
            counters.failed++;
        }
    }

    private void saveDispatch(
            Student student,
            ReminderType type,
            ReminderChannel channel,
            String recipient,
            LocalDate referenceDate,
            UUID referenceEntityId,
            String idempotencyKey,
            ReminderDispatchStatus status,
            String messagePreview,
            String errorMessage
    ) {
        ReminderDispatch dispatch = new ReminderDispatch();
        dispatch.setStudent(student);
        dispatch.setReminderType(type);
        dispatch.setChannel(channel);
        dispatch.setRecipient(truncate(recipient, 160));
        dispatch.setReferenceDate(referenceDate);
        dispatch.setReferenceEntityId(referenceEntityId);
        dispatch.setIdempotencyKey(truncate(idempotencyKey, 160));
        dispatch.setStatus(status);
        dispatch.setMessagePreview(truncate(messagePreview, 500));
        dispatch.setErrorMessage(truncate(errorMessage, 500));
        dispatchRepository.save(dispatch);
    }

    private static String firstName(String fullName) {
        if (fullName == null || fullName.isBlank()) {
            return "Aluno";
        }
        return fullName.trim().split("\\s+")[0];
    }

    private static String formatBrDate(LocalDate date) {
        return String.format("%02d/%02d/%04d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
    }

    private static String truncate(String raw, int max) {
        if (raw == null || raw.length() <= max) {
            return raw;
        }
        return raw.substring(0, max);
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

    private static class RunCounters {
        int sent;
        int skippedOptOut;
        int skippedDuplicate;
        int failed;
        int churnRiskCount;
    }
}
