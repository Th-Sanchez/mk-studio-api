package com.mkstudio.payout;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.common.ConflictException;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.payout.dto.CloseInstructorPayoutRequest;
import com.mkstudio.payout.dto.InstructorPayoutSummaryResponse;
import com.mkstudio.payout.dto.MonthlyPayoutOverviewResponse;
import com.mkstudio.payout.dto.PayoutClosingResponse;
import com.mkstudio.payout.dto.PayoutSessionItemResponse;
import com.mkstudio.payout.dto.UpdatePayoutRuleRequest;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.user.User;
import com.mkstudio.user.UserRepository;
import com.mkstudio.user.dto.UserSummaryResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InstructorPayoutService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final UserRepository userRepository;
    private final TrainingSessionRepository sessionRepository;
    private final StudentPaymentRepository paymentRepository;
    private final InstructorPayoutClosingRepository closingRepository;
    private final Clock clock;

    @Autowired
    public InstructorPayoutService(
            UserRepository userRepository,
            TrainingSessionRepository sessionRepository,
            StudentPaymentRepository paymentRepository,
            InstructorPayoutClosingRepository closingRepository
    ) {
        this(userRepository, sessionRepository, paymentRepository, closingRepository, Clock.systemUTC());
    }

    InstructorPayoutService(
            UserRepository userRepository,
            TrainingSessionRepository sessionRepository,
            StudentPaymentRepository paymentRepository,
            InstructorPayoutClosingRepository closingRepository,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.paymentRepository = paymentRepository;
        this.closingRepository = closingRepository;
        this.clock = clock;
    }

    @Transactional
    public UserSummaryResponse updatePayoutRule(UUID instructorId, UpdatePayoutRuleRequest request) {
        User user = userRepository.findById(instructorId)
                .orElseThrow(() -> new ResourceNotFoundException("Profissional não encontrado."));

        PayoutModel model = request.payoutModel();
        if (model == PayoutModel.FIXED_PER_SESSION) {
            if (request.payoutFixedCents() == null || request.payoutFixedCents() <= 0) {
                throw new IllegalArgumentException("Informe o valor fixo por sessão concluída.");
            }
            user.setPayoutModel(PayoutModel.FIXED_PER_SESSION);
            user.setPayoutFixedCents(request.payoutFixedCents());
            user.setPayoutPercentage(null);
        } else if (model == PayoutModel.PERCENTAGE) {
            if (request.payoutPercentage() == null
                    || request.payoutPercentage().compareTo(BigDecimal.ZERO) <= 0
                    || request.payoutPercentage().compareTo(BigDecimal.valueOf(100)) > 0) {
                throw new IllegalArgumentException("Informe um percentual de comissão entre 0,01% e 100%.");
            }
            user.setPayoutModel(PayoutModel.PERCENTAGE);
            user.setPayoutFixedCents(null);
            user.setPayoutPercentage(request.payoutPercentage().setScale(2, RoundingMode.HALF_UP));
        } else {
            user.setPayoutModel(PayoutModel.NONE);
            user.setPayoutFixedCents(null);
            user.setPayoutPercentage(null);
        }

        return UserSummaryResponse.from(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public MonthlyPayoutOverviewResponse getMonthlyOverview(String monthParam) {
        YearMonth ym = resolveYearMonth(monthParam);
        String refMonth = ym.toString();

        List<User> allUsers = userRepository.findAllByOrderByCreatedAtAsc();
        List<TrainingSession> monthSessions = sessionRepository
                .findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(ym.atDay(1), ym.atEndOfMonth());
        List<StudentPayment> monthPayments = paymentRepository
                .findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc(refMonth);
        List<InstructorPayoutClosing> closings = closingRepository
                .findAllByReferenceMonthOrderByInstructorNameAsc(refMonth);

        Map<UUID, InstructorPayoutClosing> closingByInstructorId = new HashMap<>();
        for (InstructorPayoutClosing closing : closings) {
            closingByInstructorId.put(closing.getInstructor().getId(), closing);
        }

        Set<UUID> activeInstructorIdsInMonth = new HashSet<>(closingByInstructorId.keySet());
        for (TrainingSession session : monthSessions) {
            if (session.getInstructorId() != null) {
                activeInstructorIdsInMonth.add(session.getInstructorId());
            }
        }

        Map<UUID, Long> studentMonthlyRevenue = computeStudentMonthlyRevenue(monthPayments, monthSessions);
        Map<UUID, Integer> studentCompletedTotal = countCompletedByStudent(monthSessions);

        List<InstructorPayoutSummaryResponse> summaries = new ArrayList<>();
        int totalCompletedSessions = 0;
        long totalPayoutCents = 0;
        int closedCount = 0;
        int paidCount = 0;

        for (User user : allUsers) {
            if (!user.isActive() && !activeInstructorIdsInMonth.contains(user.getId())) {
                continue;
            }
            InstructorPayoutSummaryResponse summary = buildInstructorSummary(
                    user,
                    monthSessions,
                    studentMonthlyRevenue,
                    studentCompletedTotal,
                    closingByInstructorId.get(user.getId())
            );
            summaries.add(summary);
            totalCompletedSessions += summary.completedSessionsCount();
            totalPayoutCents += summary.totalPayoutCents();
            if (summary.closing() != null) {
                closedCount++;
                if (summary.closing().status() == PayoutClosingStatus.PAID) {
                    paidCount++;
                }
            }
        }

        return new MonthlyPayoutOverviewResponse(
                refMonth,
                totalCompletedSessions,
                totalPayoutCents,
                closedCount,
                paidCount,
                summaries
        );
    }

    @Transactional(readOnly = true)
    public InstructorPayoutSummaryResponse getInstructorMonthlyStatement(UUID instructorId, String monthParam) {
        User user = userRepository.findById(instructorId)
                .orElseThrow(() -> new ResourceNotFoundException("Profissional não encontrado."));

        YearMonth ym = resolveYearMonth(monthParam);
        String refMonth = ym.toString();

        List<TrainingSession> monthSessions = sessionRepository
                .findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(ym.atDay(1), ym.atEndOfMonth());
        List<StudentPayment> monthPayments = paymentRepository
                .findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc(refMonth);
        InstructorPayoutClosing closing = closingRepository
                .findByInstructorIdAndReferenceMonth(instructorId, refMonth)
                .orElse(null);

        Map<UUID, Long> studentMonthlyRevenue = computeStudentMonthlyRevenue(monthPayments, monthSessions);
        Map<UUID, Integer> studentCompletedTotal = countCompletedByStudent(monthSessions);

        return buildInstructorSummary(user, monthSessions, studentMonthlyRevenue, studentCompletedTotal, closing);
    }

    @Transactional
    public PayoutClosingResponse closeMonth(CloseInstructorPayoutRequest request, AuditActor actor) {
        YearMonth ym = resolveYearMonth(request.referenceMonth());
        String refMonth = ym.toString();

        User instructor = userRepository.findById(request.instructorId())
                .orElseThrow(() -> new ResourceNotFoundException("Profissional não encontrado."));

        if (closingRepository.findByInstructorIdAndReferenceMonth(instructor.getId(), refMonth).isPresent()) {
            throw new ConflictException("O fechamento deste profissional neste mês já foi realizado.");
        }

        InstructorPayoutSummaryResponse statement = getInstructorMonthlyStatement(instructor.getId(), refMonth);

        InstructorPayoutClosing closing = new InstructorPayoutClosing();
        closing.setInstructor(instructor);
        closing.setInstructorName(instructor.getName());
        closing.setReferenceMonth(refMonth);
        closing.setPayoutModel(statement.payoutModel());
        closing.setPayoutFixedCents(statement.payoutFixedCents());
        closing.setPayoutPercentage(statement.payoutPercentage());
        closing.setCompletedSessionsCount(statement.completedSessionsCount());
        closing.setBaseRevenueCents(statement.baseRevenueCents());
        closing.setTotalPayoutCents(statement.totalPayoutCents());
        closing.setStatus(PayoutClosingStatus.CLOSED);
        closing.setNotes(NormalizationUtils.trimToNull(request.notes()));
        closing.setClosedAt(clock.instant());
        if (actor != null) {
            closing.setClosedByUserId(actor.userId());
            closing.setClosedByEmail(actor.email());
            closing.setClosedByName(resolveActorDisplayName(actor));
        }

        return PayoutClosingResponse.from(closingRepository.save(closing));
    }

    @Transactional
    public PayoutClosingResponse markPaid(UUID closingId, AuditActor actor) {
        InstructorPayoutClosing closing = closingRepository.findById(closingId)
                .orElseThrow(() -> new ResourceNotFoundException("Fechamento mensal não encontrado."));

        if (closing.getStatus() == PayoutClosingStatus.PAID) {
            return PayoutClosingResponse.from(closing);
        }

        closing.setStatus(PayoutClosingStatus.PAID);
        closing.setPaidAt(clock.instant());
        closing.setPaidByName(actor != null ? resolveActorDisplayName(actor) : "Administrador");
        return PayoutClosingResponse.from(closingRepository.save(closing));
    }

    @Transactional
    public void reopenClosing(UUID closingId) {
        InstructorPayoutClosing closing = closingRepository.findById(closingId)
                .orElseThrow(() -> new ResourceNotFoundException("Fechamento mensal não encontrado."));

        if (closing.getStatus() == PayoutClosingStatus.PAID) {
            throw new IllegalArgumentException("Fechamentos já pagos não podem ser reabertos.");
        }
        closingRepository.delete(closing);
    }

    private InstructorPayoutSummaryResponse buildInstructorSummary(
            User user,
            List<TrainingSession> monthSessions,
            Map<UUID, Long> studentMonthlyRevenue,
            Map<UUID, Integer> studentCompletedTotal,
            InstructorPayoutClosing closing
    ) {
        PayoutModel model = user.getPayoutModel() != null ? user.getPayoutModel() : PayoutModel.NONE;
        Integer fixedCents = user.getPayoutFixedCents();
        BigDecimal pct = user.getPayoutPercentage();

        List<TrainingSession> completed = new ArrayList<>();
        int ignoredCount = 0;

        for (TrainingSession session : monthSessions) {
            if (!user.getId().equals(session.getInstructorId())) {
                continue;
            }
            if (session.getStatus() == TrainingSessionStatus.COMPLETED) {
                completed.add(session);
            } else if (session.getStatus() == TrainingSessionStatus.CANCELED
                    || session.getStatus() == TrainingSessionStatus.MISSED) {
                ignoredCount++;
            }
        }

        Map<UUID, Integer> instructorCompletedByStudent = new HashMap<>();
        List<PayoutSessionItemResponse> items = new ArrayList<>(completed.size());
        for (TrainingSession session : completed) {
            UUID studentId = session.getStudent().getId();
            instructorCompletedByStudent.merge(studentId, 1, Integer::sum);

            long studentBase = studentMonthlyRevenue.getOrDefault(studentId, 0L);
            int studentTotal = Math.max(1, studentCompletedTotal.getOrDefault(studentId, 1));
            long attributedRevenue = Math.round((double) studentBase / studentTotal);
            long sessionPayout = switch (model) {
                case FIXED_PER_SESSION -> fixedCents != null ? fixedCents : 0L;
                case PERCENTAGE -> pct != null
                        ? Math.round(attributedRevenue * pct.doubleValue() / 100.0)
                        : 0L;
                case NONE -> 0L;
            };

            items.add(new PayoutSessionItemResponse(
                    session.getId(),
                    session.getSessionDate(),
                    session.getStartTime(),
                    session.getEndTime(),
                    studentId,
                    session.getStudent().getFullName(),
                    attributedRevenue,
                    sessionPayout
            ));
        }

        long baseRevenueCents = 0L;
        for (Map.Entry<UUID, Integer> entry : instructorCompletedByStudent.entrySet()) {
            UUID studentId = entry.getKey();
            long studentBase = studentMonthlyRevenue.getOrDefault(studentId, 0L);
            int studentTotal = Math.max(1, studentCompletedTotal.getOrDefault(studentId, 1));
            baseRevenueCents += Math.round(studentBase * ((double) entry.getValue() / studentTotal));
        }

        long totalPayoutCents = switch (model) {
            case FIXED_PER_SESSION -> (long) completed.size() * (fixedCents != null ? fixedCents : 0L);
            case PERCENTAGE -> pct != null
                    ? Math.round(baseRevenueCents * pct.doubleValue() / 100.0)
                    : 0L;
            case NONE -> 0L;
        };

        return new InstructorPayoutSummaryResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.isActive(),
                model,
                fixedCents,
                pct,
                completed.size(),
                ignoredCount,
                baseRevenueCents,
                totalPayoutCents,
                closing != null ? PayoutClosingResponse.from(closing) : null,
                items
        );
    }

    private Map<UUID, Long> computeStudentMonthlyRevenue(
            List<StudentPayment> monthPayments,
            List<TrainingSession> monthSessions
    ) {
        Map<UUID, Long> revenue = new HashMap<>();
        for (StudentPayment payment : monthPayments) {
            if (payment.getStatus() == PaymentStatus.CANCELED) {
                continue;
            }
            revenue.merge(payment.getStudent().getId(), (long) payment.getAmountCents(), Long::sum);
        }

        // Fallback to student's configured monthlyFeeCents when no payment was issued in the month
        for (TrainingSession session : monthSessions) {
            UUID studentId = session.getStudent().getId();
            if (!revenue.containsKey(studentId)) {
                Integer fee = session.getStudent().getMonthlyFeeCents();
                if (fee != null && fee > 0) {
                    revenue.put(studentId, fee.longValue());
                }
            }
        }
        return revenue;
    }

    private Map<UUID, Integer> countCompletedByStudent(List<TrainingSession> monthSessions) {
        Map<UUID, Integer> counts = new HashMap<>();
        for (TrainingSession session : monthSessions) {
            if (session.getStatus() == TrainingSessionStatus.COMPLETED) {
                counts.merge(session.getStudent().getId(), 1, Integer::sum);
            }
        }
        return counts;
    }

    private YearMonth resolveYearMonth(String monthParam) {
        if (monthParam == null || monthParam.isBlank()) {
            return YearMonth.from(LocalDate.now(clock.withZone(SAO_PAULO)));
        }
        try {
            return YearMonth.parse(monthParam.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Formato de mês inválido. Utilize YYYY-MM.");
        }
    }

    private static String resolveActorDisplayName(AuditActor actor) {
        if (actor.name() != null && !actor.name().isBlank()) {
            return actor.name().trim();
        }
        if (actor.email() != null && !actor.email().isBlank()) {
            return actor.email().trim();
        }
        return "Administrador";
    }
}
