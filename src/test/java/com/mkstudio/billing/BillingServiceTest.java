package com.mkstudio.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.billing.dto.CreatePaymentRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingResponse;
import com.mkstudio.billing.dto.MarkPaymentPaidRequest;
import com.mkstudio.billing.dto.MonthlyBillingSummaryResponse;
import com.mkstudio.billing.dto.PaymentResponse;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class BillingServiceTest {

    @Mock
    private StudentPaymentRepository paymentRepository;

    @Mock
    private StudentRepository studentRepository;

    private BillingService billingService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-14T12:00:00Z"), ZoneOffset.UTC);
        billingService = new BillingService(paymentRepository, studentRepository, fixedClock);
    }

    @Test
    void computesMonthlySummaryOverdueFlagAndStatusFiltering() {
        Student maria = buildStudent(UUID.randomUUID(), "Maria Silva");
        Student joao = buildStudent(UUID.randomUUID(), "João Santos");

        StudentPayment paid = buildPayment(maria, "Mensalidade Dezembro", 35000, LocalDate.of(2026, 12, 5), PaymentStatus.PAID);
        StudentPayment overdue = buildPayment(joao, "Mensalidade Dezembro", 40000, LocalDate.of(2026, 12, 10), PaymentStatus.PENDING);
        StudentPayment upcoming = buildPayment(maria, "Avaliação Extra", 10000, LocalDate.of(2026, 12, 20), PaymentStatus.PENDING);
        StudentPayment canceled = buildPayment(joao, "Taxa Cancelada", 5000, LocalDate.of(2026, 12, 8), PaymentStatus.CANCELED);

        when(paymentRepository.findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc("2026-12"))
                .thenReturn(List.of(paid, overdue, upcoming, canceled));

        MonthlyBillingSummaryResponse summary = billingService.getMonthlyBilling("2026-12", null, "OVERDUE");

        assertThat(summary.totalCount()).isEqualTo(4);
        assertThat(summary.paidCount()).isEqualTo(1);
        assertThat(summary.pendingCount()).isEqualTo(2);
        assertThat(summary.overdueCount()).isEqualTo(1);
        assertThat(summary.canceledCount()).isEqualTo(1);
        assertThat(summary.receivedAmountCents()).isEqualTo(35000);
        assertThat(summary.pendingAmountCents()).isEqualTo(50000);
        assertThat(summary.overdueAmountCents()).isEqualTo(40000);
        assertThat(summary.expectedAmountCents()).isEqualTo(85000);
        assertThat(summary.payments()).hasSize(1);
        assertThat(summary.payments().get(0).studentFullName()).isEqualTo("João Santos");
        assertThat(summary.payments().get(0).overdue()).isTrue();
    }

    @Test
    void createsMarksPaidReopensAndRejectsPayingCanceledPayment() {
        UUID studentId = UUID.randomUUID();
        Student student = buildStudent(studentId, "Ana Paula");
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(paymentRepository.save(any(StudentPayment.class))).thenAnswer(inv -> {
            StudentPayment p = inv.getArgument(0);
            if (p.getId() == null) p.setId(UUID.randomUUID());
            return p;
        });

        AuditActor actor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", null, null);
        PaymentResponse created = billingService.create(new CreatePaymentRequest(
                studentId,
                "  Mensalidade 3x  ",
                "2026-12",
                45000,
                LocalDate.of(2026, 12, 18),
                PaymentMethod.PIX,
                null
        ), actor);

        assertThat(created.description()).isEqualTo("Mensalidade 3x");
        assertThat(created.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(created.pixCopyPaste()).startsWith("000201");
        assertThat(created.pixQrCodeDataUrl()).startsWith("data:image/svg+xml;base64,");
        assertThat(created.pixTxid()).isNotBlank();

        StudentPayment entity = buildPayment(student, "Mensalidade 3x", 45000, LocalDate.of(2026, 12, 18), PaymentStatus.PENDING);
        when(paymentRepository.findWithStudentById(entity.getId())).thenReturn(Optional.of(entity));

        PaymentResponse renewed = billingService.issueOrRenewPix(entity.getId());
        assertThat(renewed.pixCopyPaste()).startsWith("000201");
        assertThat(renewed.pixQrCodeDataUrl()).startsWith("data:image/svg+xml;base64,");
        assertThat(renewed.pixTxid()).isNotBlank();

        PaymentResponse paid = billingService.markPaid(
                entity.getId(),
                new MarkPaymentPaidRequest(PaymentMethod.PIX, null, "Comprovante enviado")
        );
        assertThat(paid.status()).isEqualTo(PaymentStatus.PAID);
        assertThat(paid.paidAt()).isNotNull();

        PaymentResponse reopened = billingService.reopen(entity.getId());
        assertThat(reopened.status()).isEqualTo(PaymentStatus.PENDING);
        assertThat(reopened.paidAt()).isNull();

        billingService.cancel(entity.getId());
        assertThatThrownBy(() -> billingService.markPaid(
                entity.getId(),
                new MarkPaymentPaidRequest(PaymentMethod.CASH, null, null)
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cancelada");
    }

    @Test
    void rejectsInvalidMonthOrMissingStudent() {
        assertThatThrownBy(() -> billingService.getMonthlyBilling("12-2026", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("AAAA-MM");

        UUID missingId = UUID.randomUUID();
        when(studentRepository.existsById(missingId)).thenReturn(false);
        assertThatThrownBy(() -> billingService.listStudentPayments(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void generateMonthlySupportsDryRunPreviewAndIdempotentCreation() {
        Student eligible = buildStudent(UUID.randomUUID(), "Maria Silva");
        eligible.setStatus(StudentStatus.ACTIVE);
        eligible.setPlanName("Plano 3x");
        eligible.setMonthlyFeeCents(35000);
        eligible.setBillingDueDay((short) 10);

        Student alreadyBilled = buildStudent(UUID.randomUUID(), "João Santos");
        alreadyBilled.setStatus(StudentStatus.ACTIVE);
        alreadyBilled.setPlanName("Plano 2x");
        alreadyBilled.setMonthlyFeeCents(28000);
        alreadyBilled.setBillingDueDay((short) 5);

        Student missingPlan = buildStudent(UUID.randomUUID(), "Carla Dias");
        missingPlan.setStatus(StudentStatus.ACTIVE);

        when(studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE))
                .thenReturn(List.of(eligible, alreadyBilled, missingPlan));
        when(paymentRepository.findBilledStudentIdsByReferenceMonth("2026-12"))
                .thenReturn(List.of(alreadyBilled.getId()));

        AuditActor actor = new AuditActor(UUID.randomUUID(), "admin@mkstudio.local", "Personal MK", null, null);

        GenerateMonthlyBillingResponse preview = billingService.generateMonthly(
                new GenerateMonthlyBillingRequest("2026-12", true),
                actor
        );
        assertThat(preview.dryRun()).isTrue();
        assertThat(preview.eligibleCount()).isEqualTo(1);
        assertThat(preview.generatedCount()).isZero();
        assertThat(preview.alreadyBilledCount()).isEqualTo(1);
        assertThat(preview.missingPlanCount()).isEqualTo(1);
        assertThat(preview.totalAmountCents()).isEqualTo(35000);
        assertThat(preview.candidates().get(0).dueDate()).isEqualTo(LocalDate.of(2026, 12, 10));
        verify(paymentRepository, never()).saveAll(any());

        when(paymentRepository.saveAll(any())).thenAnswer(inv -> {
            List<StudentPayment> list = inv.getArgument(0);
            for (StudentPayment p : list) {
                p.setId(UUID.randomUUID());
            }
            return list;
        });

        GenerateMonthlyBillingResponse generated = billingService.generateMonthly(
                new GenerateMonthlyBillingRequest("2026-12", false),
                actor
        );
        assertThat(generated.dryRun()).isFalse();
        assertThat(generated.generatedCount()).isEqualTo(1);
        assertThat(generated.generatedPayments().get(0).description()).isEqualTo("Plano 3x — Dezembro/2026");

        // Second run with both students billed is a no-op
        when(paymentRepository.findBilledStudentIdsByReferenceMonth("2026-12"))
                .thenReturn(List.of(alreadyBilled.getId(), eligible.getId()));
        GenerateMonthlyBillingResponse secondRun = billingService.generateMonthly(
                new GenerateMonthlyBillingRequest("2026-12", false),
                actor
        );
        assertThat(secondRun.eligibleCount()).isZero();
        assertThat(secondRun.generatedCount()).isZero();
        assertThat(secondRun.alreadyBilledCount()).isEqualTo(2);
    }

    private static Student buildStudent(UUID id, String fullName) {
        Student student = new Student();
        student.setId(id);
        student.setFullName(fullName);
        student.setPhone("11987654321");
        return student;
    }

    private static StudentPayment buildPayment(
            Student student,
            String description,
            int amountCents,
            LocalDate dueDate,
            PaymentStatus status
    ) {
        StudentPayment payment = new StudentPayment();
        payment.setId(UUID.randomUUID());
        payment.setStudent(student);
        payment.setDescription(description);
        payment.setReferenceMonth("2026-12");
        payment.setAmountCents(amountCents);
        payment.setDueDate(dueDate);
        payment.setStatus(status);
        if (status == PaymentStatus.PAID) {
            payment.setPaymentMethod(PaymentMethod.PIX);
            payment.setPaidAt(Instant.parse("2026-12-05T15:00:00Z"));
        }
        return payment;
    }
}
