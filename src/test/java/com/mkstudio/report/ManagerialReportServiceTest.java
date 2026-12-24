package com.mkstudio.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.mkstudio.billing.PaymentStatus;
import com.mkstudio.billing.StudentPayment;
import com.mkstudio.billing.StudentPaymentRepository;
import com.mkstudio.report.dto.ManagerialReportResponse;
import com.mkstudio.report.dto.MonthlyMetricPointResponse;
import com.mkstudio.report.dto.OccupancyCellResponse;
import com.mkstudio.schedule.TrainingSession;
import com.mkstudio.schedule.TrainingSessionRepository;
import com.mkstudio.schedule.TrainingSessionStatus;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ManagerialReportServiceTest {

    private static final ZoneId SP_ZONE = ZoneId.of("America/Sao_Paulo");
    // 2026-12-24 10:00 SP
    private static final Instant FIXED_NOW = Instant.parse("2026-12-24T13:00:00Z");

    @Mock
    private StudentPaymentRepository paymentRepository;

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private TrainingSessionRepository sessionRepository;

    private ManagerialReportService reportService;
    private ManagerialReportExportService exportService;

    @BeforeEach
    void setUp() {
        reportService = new ManagerialReportService(
                paymentRepository,
                studentRepository,
                sessionRepository,
                Clock.fixed(FIXED_NOW, SP_ZONE)
        );
        exportService = new ManagerialReportExportService();
    }

    @Test
    void buildsSixMonthReportWithRevenueChurnOccupancyAndExports() throws Exception {
        // Students
        Student activeOld = buildStudent(StudentStatus.ACTIVE, Instant.parse("2026-06-10T12:00:00Z"), null);
        Student activeNew = buildStudent(StudentStatus.ACTIVE, Instant.parse("2026-12-05T12:00:00Z"), null);
        Student churned = buildStudent(
                StudentStatus.INACTIVE,
                Instant.parse("2026-07-01T12:00:00Z"),
                Instant.parse("2026-11-20T12:00:00Z")
        );

        // Payments (CANCELED must be ignored)
        StudentPayment paid = buildPayment("2026-11", 35000, PaymentStatus.PAID, LocalDate.of(2026, 11, 10));
        StudentPayment overdue = buildPayment("2026-12", 40000, PaymentStatus.PENDING, LocalDate.of(2026, 12, 10));
        StudentPayment notYetDue = buildPayment("2026-12", 25000, PaymentStatus.PENDING, LocalDate.of(2026, 12, 28));
        StudentPayment canceled = buildPayment("2026-12", 99999, PaymentStatus.CANCELED, LocalDate.of(2026, 12, 5));

        // Sessions (2 on Monday 08:00, 1 canceled ignored)
        TrainingSession s1 = buildSession(LocalDate.of(2026, 12, 7), LocalTime.of(8, 0), TrainingSessionStatus.COMPLETED);
        TrainingSession s2 = buildSession(LocalDate.of(2026, 12, 14), LocalTime.of(8, 30), TrainingSessionStatus.COMPLETED);
        TrainingSession s3 = buildSession(LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), TrainingSessionStatus.MISSED);
        TrainingSession s4 = buildSession(LocalDate.of(2026, 12, 15), LocalTime.of(10, 0), TrainingSessionStatus.CANCELED);

        when(paymentRepository.findAllByReferenceMonthBetweenOrderByReferenceMonthAsc("2026-07", "2026-12"))
                .thenReturn(List.of(paid, overdue, notYetDue, canceled));
        when(sessionRepository.findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 12, 31)
        )).thenReturn(List.of(s1, s2, s3, s4));
        when(studentRepository.findAll()).thenReturn(List.of(activeOld, activeNew, churned));

        ManagerialReportResponse report = reportService.buildReport(6, null, null);

        assertThat(report.fromMonth()).isEqualTo("2026-07");
        assertThat(report.toMonth()).isEqualTo("2026-12");
        assertThat(report.monthsCount()).isEqualTo(6);
        assertThat(report.monthlySeries()).hasSize(6);

        // Revenue ignores canceled (99999)
        assertThat(report.summary().totalExpectedCents()).isEqualTo(100000);
        assertThat(report.summary().totalReceivedCents()).isEqualTo(35000);
        assertThat(report.summary().totalPendingCents()).isEqualTo(65000);
        assertThat(report.summary().totalOverdueCents()).isEqualTo(40000);
        assertThat(report.summary().collectionRatePercent()).isEqualTo(35.0);
        assertThat(report.summary().delinquencyRatePercent()).isEqualTo(40.0);

        // Students & churn
        assertThat(report.summary().activeStudentsNow()).isEqualTo(2);
        assertThat(report.summary().newStudentsInPeriod()).isEqualTo(2); // Jul + Dec
        assertThat(report.summary().churnedStudentsInPeriod()).isEqualTo(1); // Nov

        MonthlyMetricPointResponse nov = report.monthlySeries().stream()
                .filter(p -> p.month().equals("2026-11"))
                .findFirst().orElseThrow();
        assertThat(nov.churnedStudentsCount()).isEqualTo(1);
        assertThat(nov.activeBaseEstimate()).isEqualTo(2); // activeOld + churned
        assertThat(nov.churnRatePercent()).isEqualTo(50.0);
        assertThat(nov.retentionRatePercent()).isEqualTo(50.0);

        // Occupancy & sessions (canceled ignored)
        assertThat(report.summary().totalSessionsInPeriod()).isEqualTo(3);
        assertThat(report.summary().completedSessionsInPeriod()).isEqualTo(2);
        assertThat(report.summary().attendanceRatePercent()).isEqualTo(66.7);
        assertThat(report.maxCellSessions()).isEqualTo(2);
        assertThat(report.summary().peakDayLabel()).isEqualTo("Segunda");
        assertThat(report.summary().peakHourSlot()).isEqualTo("08:00–09:00");

        OccupancyCellResponse peakCell = report.occupancyHeatmap().stream()
                .filter(c -> c.dayOfWeek() == 1 && c.hour() == 8)
                .findFirst().orElseThrow();
        assertThat(peakCell.sessionCount()).isEqualTo(2);
        assertThat(peakCell.intensityPercent()).isEqualTo(100);

        // CSV export (UTF-8 BOM + headers)
        byte[] csvBytes = exportService.toCsv(report);
        String csv = new String(csvBytes, StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF");
        assertThat(csv).contains("MK STUDIO — RELATORIO GERENCIAL");
        assertThat(csv).contains("EVOLUCAO MENSAL");
        assertThat(csv).contains("OCUPACAO DA AGENDA");

        // PDF export (valid %PDF header)
        byte[] pdfBytes = exportService.toPdf(report);
        assertThat(pdfBytes.length).isGreaterThan(500);
        assertThat(new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
    }

    @Test
    void validatesCustomPeriodBoundariesAndFormat() {
        assertThatThrownBy(() -> reportService.buildReport(null, "2026-12", "2026-06"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("posterior");

        assertThatThrownBy(() -> reportService.buildReport(null, "2024-01", "2026-12"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("24 meses");

        assertThatThrownBy(() -> reportService.buildReport(null, "2026-01", null))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> reportService.buildReport(null, "invalid", "2026-12"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("YYYY-MM");

        assertThatThrownBy(() -> reportService.buildReport(0, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Student buildStudent(StudentStatus status, Instant createdAt, Instant inactivatedAt)
            throws Exception {
        Student s = new Student();
        s.setId(UUID.randomUUID());
        s.setStatus(status);
        s.setInactivatedAt(inactivatedAt);
        Field createdAtField = Student.class.getDeclaredField("createdAt");
        createdAtField.setAccessible(true);
        createdAtField.set(s, createdAt);
        return s;
    }

    private static StudentPayment buildPayment(
            String month,
            int amountCents,
            PaymentStatus status,
            LocalDate dueDate
    ) {
        StudentPayment p = new StudentPayment();
        p.setId(UUID.randomUUID());
        p.setReferenceMonth(month);
        p.setAmountCents(amountCents);
        p.setStatus(status);
        p.setDueDate(dueDate);
        return p;
    }

    private static TrainingSession buildSession(LocalDate date, LocalTime start, TrainingSessionStatus status) {
        TrainingSession s = new TrainingSession();
        s.setId(UUID.randomUUID());
        s.setSessionDate(date);
        s.setStartTime(start);
        s.setEndTime(start.plusHours(1));
        s.setStatus(status);
        return s;
    }
}
