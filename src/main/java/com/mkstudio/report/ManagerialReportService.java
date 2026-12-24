package com.mkstudio.report;

import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.report.dto.ManagerialReportResponse;
import com.mkstudio.report.dto.ManagerialReportSummaryResponse;
import com.mkstudio.report.dto.MonthlyMetricPointResponse;
import com.mkstudio.report.dto.OccupancyCellResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManagerialReportService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final int DEFAULT_MONTHS = 6;
    private static final int MAX_MONTHS = 24;
    private static final int MIN_HOUR = 6;
    private static final int MAX_HOUR = 21;

    private static final String[] DAY_SHORT_LABELS = {
            "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom"
    };
    private static final String[] DAY_FULL_LABELS = {
            "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado", "Domingo"
    };

    private record PeriodBounds(YearMonth from, YearMonth to, int monthsCount) {
    }

    private static final class MonthAccumulator {
        long expectedCents;
        long receivedCents;
        long overdueCents;
        int completedSessions;
        int missedSessions;
    }

    private static final class OccupancyAccumulator {
        int sessionCount;
        int completedCount;
    }

    private final StudentPaymentRepository paymentRepository;
    private final StudentRepository studentRepository;
    private final TrainingSessionRepository sessionRepository;
    private final Clock clock;

    @Autowired
    public ManagerialReportService(
            StudentPaymentRepository paymentRepository,
            StudentRepository studentRepository,
            TrainingSessionRepository sessionRepository
    ) {
        this(paymentRepository, studentRepository, sessionRepository, Clock.systemUTC());
    }

    ManagerialReportService(
            StudentPaymentRepository paymentRepository,
            StudentRepository studentRepository,
            TrainingSessionRepository sessionRepository,
            Clock clock
    ) {
        this.paymentRepository = paymentRepository;
        this.studentRepository = studentRepository;
        this.sessionRepository = sessionRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ManagerialReportResponse buildReport(
            Integer months,
            String fromMonthParam,
            String toMonthParam
    ) {
        Instant now = clock.instant();
        LocalDate todaySp = LocalDate.now(clock.withZone(SAO_PAULO));
        PeriodBounds period = resolvePeriod(months, fromMonthParam, toMonthParam, YearMonth.from(todaySp));

        Map<String, MonthAccumulator> byMonth = new HashMap<>();
        List<YearMonth> monthList = new ArrayList<>(period.monthsCount());
        for (YearMonth ym = period.from(); !ym.isAfter(period.to()); ym = ym.plusMonths(1)) {
            monthList.add(ym);
            byMonth.put(ym.toString(), new MonthAccumulator());
        }

        // 1. Financeiro
        List<StudentPayment> payments = paymentRepository
                .findAllByReferenceMonthBetweenOrderByReferenceMonthAsc(
                        period.from().toString(),
                        period.to().toString()
                );

        long totalExpected = 0;
        long totalReceived = 0;
        long totalPending = 0;
        long totalOverdue = 0;

        for (StudentPayment payment : payments) {
            if (payment.getStatus() == PaymentStatus.CANCELED) {
                continue;
            }
            MonthAccumulator acc = byMonth.get(payment.getReferenceMonth());
            if (acc == null) {
                continue;
            }
            long amount = payment.getAmountCents();
            acc.expectedCents += amount;
            totalExpected += amount;

            if (payment.getStatus() == PaymentStatus.PAID) {
                acc.receivedCents += amount;
                totalReceived += amount;
            } else if (payment.getStatus() == PaymentStatus.PENDING) {
                totalPending += amount;
                if (payment.getDueDate() != null && payment.getDueDate().isBefore(todaySp)) {
                    acc.overdueCents += amount;
                    totalOverdue += amount;
                }
            }
        }

        // 2. Sessões e ocupação da agenda
        List<TrainingSession> sessions = sessionRepository
                .findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                        period.from().atDay(1),
                        period.to().atEndOfMonth()
                );

        OccupancyAccumulator[][] grid = new OccupancyAccumulator[7][MAX_HOUR - MIN_HOUR + 1];
        for (int d = 0; d < 7; d++) {
            for (int h = 0; h < grid[d].length; h++) {
                grid[d][h] = new OccupancyAccumulator();
            }
        }

        int totalSessions = 0;
        int totalCompleted = 0;
        int totalMissed = 0;

        for (TrainingSession session : sessions) {
            if (session.getStatus() == TrainingSessionStatus.CANCELED) {
                continue;
            }
            totalSessions++;
            String monthKey = YearMonth.from(session.getSessionDate()).toString();
            MonthAccumulator acc = byMonth.get(monthKey);

            if (session.getStatus() == TrainingSessionStatus.COMPLETED) {
                totalCompleted++;
                if (acc != null) {
                    acc.completedSessions++;
                }
            } else if (session.getStatus() == TrainingSessionStatus.MISSED) {
                totalMissed++;
                if (acc != null) {
                    acc.missedSessions++;
                }
            }

            int dayIdx = session.getSessionDate().getDayOfWeek().getValue() - 1;
            int clampedHour = Math.max(MIN_HOUR, Math.min(MAX_HOUR, session.getStartTime().getHour()));
            int hourIdx = clampedHour - MIN_HOUR;
            grid[dayIdx][hourIdx].sessionCount++;
            if (session.getStatus() == TrainingSessionStatus.COMPLETED) {
                grid[dayIdx][hourIdx].completedCount++;
            }
        }

        int maxCellSessions = 0;
        int peakDayIdx = -1;
        int peakHour = -1;
        for (int d = 0; d < 7; d++) {
            for (int hIdx = 0; hIdx < grid[d].length; hIdx++) {
                int count = grid[d][hIdx].sessionCount;
                if (count > maxCellSessions) {
                    maxCellSessions = count;
                    peakDayIdx = d;
                    peakHour = MIN_HOUR + hIdx;
                }
            }
        }

        List<OccupancyCellResponse> heatmap = new ArrayList<>(7 * (MAX_HOUR - MIN_HOUR + 1));
        for (int d = 0; d < 7; d++) {
            for (int hIdx = 0; hIdx < grid[d].length; hIdx++) {
                int hour = MIN_HOUR + hIdx;
                OccupancyAccumulator cell = grid[d][hIdx];
                int intensity = maxCellSessions > 0
                        ? (int) Math.round((cell.sessionCount * 100.0) / maxCellSessions)
                        : 0;
                heatmap.add(new OccupancyCellResponse(
                        d + 1,
                        DAY_SHORT_LABELS[d],
                        hour,
                        cell.sessionCount,
                        cell.completedCount,
                        intensity
                ));
            }
        }

        // 3. Alunos: retenção e churn mensal
        List<Student> students = studentRepository.findAll();
        int activeStudentsNow = 0;
        for (Student student : students) {
            if (student.getStatus() == StudentStatus.ACTIVE) {
                activeStudentsNow++;
            }
        }

        int newStudentsInPeriod = 0;
        int churnedStudentsInPeriod = 0;
        double retentionSum = 0.0;
        List<MonthlyMetricPointResponse> monthlySeries = new ArrayList<>(monthList.size());

        for (YearMonth ym : monthList) {
            Instant monthStart = ym.atDay(1).atStartOfDay(SAO_PAULO).toInstant();
            Instant monthEndExclusive = ym.plusMonths(1).atDay(1).atStartOfDay(SAO_PAULO).toInstant();

            int newCount = 0;
            int churnCount = 0;
            int activeBase = 0;

            for (Student student : students) {
                Instant createdAt = student.getCreatedAt();
                Instant inactivatedAt = student.getInactivatedAt();

                if (createdAt != null && !createdAt.isBefore(monthStart) && createdAt.isBefore(monthEndExclusive)) {
                    newCount++;
                }
                if (student.getStatus() == StudentStatus.INACTIVE
                        && inactivatedAt != null
                        && !inactivatedAt.isBefore(monthStart)
                        && inactivatedAt.isBefore(monthEndExclusive)) {
                    churnCount++;
                }
                if (createdAt != null
                        && createdAt.isBefore(monthEndExclusive)
                        && (inactivatedAt == null || !inactivatedAt.isBefore(monthStart))) {
                    activeBase++;
                }
            }

            newStudentsInPeriod += newCount;
            churnedStudentsInPeriod += churnCount;

            double churnRate = activeBase > 0 ? round1((churnCount * 100.0) / activeBase) : 0.0;
            double retentionRate = Math.max(0.0, round1(100.0 - churnRate));
            retentionSum += retentionRate;

            MonthAccumulator acc = byMonth.get(ym.toString());
            double delinquencyRate = acc.expectedCents > 0
                    ? round1((acc.overdueCents * 100.0) / acc.expectedCents)
                    : 0.0;

            monthlySeries.add(new MonthlyMetricPointResponse(
                    ym.toString(),
                    acc.expectedCents,
                    acc.receivedCents,
                    acc.overdueCents,
                    delinquencyRate,
                    newCount,
                    churnCount,
                    activeBase,
                    churnRate,
                    retentionRate,
                    acc.completedSessions,
                    acc.missedSessions
            ));
        }

        double collectionRate = totalExpected > 0 ? round1((totalReceived * 100.0) / totalExpected) : 0.0;
        double delinquencyRate = totalExpected > 0 ? round1((totalOverdue * 100.0) / totalExpected) : 0.0;
        double averageRetention = monthlySeries.isEmpty() ? 100.0 : round1(retentionSum / monthlySeries.size());
        int resolvedSessions = totalCompleted + totalMissed;
        double attendanceRate = resolvedSessions > 0 ? round1((totalCompleted * 100.0) / resolvedSessions) : 0.0;

        String peakDayLabel = peakDayIdx >= 0 ? DAY_FULL_LABELS[peakDayIdx] : null;
        String peakHourSlot = peakHour >= 0
                ? String.format("%02d:00–%02d:00", peakHour, peakHour + 1)
                : null;

        ManagerialReportSummaryResponse summary = new ManagerialReportSummaryResponse(
                totalExpected,
                totalReceived,
                totalPending,
                totalOverdue,
                collectionRate,
                delinquencyRate,
                activeStudentsNow,
                newStudentsInPeriod,
                churnedStudentsInPeriod,
                averageRetention,
                totalSessions,
                totalCompleted,
                attendanceRate,
                peakDayLabel,
                peakHourSlot
        );

        return new ManagerialReportResponse(
                period.from().toString(),
                period.to().toString(),
                period.monthsCount(),
                now,
                summary,
                monthlySeries,
                maxCellSessions,
                heatmap
        );
    }

    private PeriodBounds resolvePeriod(
            Integer months,
            String fromMonthParam,
            String toMonthParam,
            YearMonth currentMonth
    ) {
        boolean hasFrom = fromMonthParam != null && !fromMonthParam.isBlank();
        boolean hasTo = toMonthParam != null && !toMonthParam.isBlank();

        if (hasFrom || hasTo) {
            if (!hasFrom || !hasTo) {
                throw new IllegalArgumentException("Informe tanto o mês inicial quanto o mês final (formato YYYY-MM).");
            }
            YearMonth from;
            YearMonth to;
            try {
                from = YearMonth.parse(fromMonthParam.trim());
                to = YearMonth.parse(toMonthParam.trim());
            } catch (DateTimeParseException ex) {
                throw new IllegalArgumentException("Formato de mês inválido. Utilize YYYY-MM.");
            }
            if (to.isBefore(from)) {
                throw new IllegalArgumentException("O mês final deve ser igual ou posterior ao mês inicial.");
            }
            long count = ChronoUnit.MONTHS.between(from, to) + 1;
            if (count > MAX_MONTHS) {
                throw new IllegalArgumentException("O intervalo máximo do relatório gerencial é de 24 meses.");
            }
            return new PeriodBounds(from, to, (int) count);
        }

        int effectiveMonths = months == null ? DEFAULT_MONTHS : months;
        if (effectiveMonths < 1 || effectiveMonths > MAX_MONTHS) {
            throw new IllegalArgumentException("O período deve estar entre 1 e 24 meses.");
        }
        YearMonth from = currentMonth.minusMonths(effectiveMonths - 1L);
        return new PeriodBounds(from, currentMonth, effectiveMonths);
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }
}
