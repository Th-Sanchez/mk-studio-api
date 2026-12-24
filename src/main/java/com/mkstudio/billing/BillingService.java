package com.mkstudio.billing;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.billing.dto.CreatePaymentRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingResponse;
import com.mkstudio.billing.dto.MarkPaymentPaidRequest;
import com.mkstudio.billing.dto.MonthlyBillingSummaryResponse;
import com.mkstudio.billing.dto.PaymentResponse;
import com.mkstudio.billing.pix.PixCodeResult;
import com.mkstudio.billing.pix.PixKeyQrCodeService;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.Student;
import com.mkstudio.student.StudentRepository;
import com.mkstudio.student.StudentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingService {

    private final StudentPaymentRepository paymentRepository;
    private final StudentRepository studentRepository;
    private final PixKeyQrCodeService pixKeyQrCodeService;
    private final Clock clock;

    @Autowired
    public BillingService(
            StudentPaymentRepository paymentRepository,
            StudentRepository studentRepository,
            PixKeyQrCodeService pixKeyQrCodeService
    ) {
        this(paymentRepository, studentRepository, pixKeyQrCodeService, Clock.systemDefaultZone());
    }

    BillingService(StudentPaymentRepository paymentRepository, StudentRepository studentRepository, Clock clock) {
        this(paymentRepository, studentRepository, PixKeyQrCodeService.localFallback(), clock);
    }

    BillingService(
            StudentPaymentRepository paymentRepository,
            StudentRepository studentRepository,
            PixKeyQrCodeService pixKeyQrCodeService,
            Clock clock
    ) {
        this.paymentRepository = paymentRepository;
        this.studentRepository = studentRepository;
        this.pixKeyQrCodeService = pixKeyQrCodeService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MonthlyBillingSummaryResponse getMonthlyBilling(
            String referenceMonth,
            UUID studentId,
            String statusFilter
    ) {
        String effectiveMonth = normalizeReferenceMonth(referenceMonth);
        LocalDate today = LocalDate.now(clock);

        List<PaymentResponse> monthPayments = paymentRepository
                .findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc(effectiveMonth)
                .stream()
                .filter(p -> studentId == null || p.getStudent().getId().equals(studentId))
                .map(p -> PaymentResponse.from(p, today))
                .toList();

        long paidCount = 0;
        long pendingCount = 0;
        long overdueCount = 0;
        long canceledCount = 0;
        long receivedAmountCents = 0;
        long pendingAmountCents = 0;
        long overdueAmountCents = 0;

        for (PaymentResponse item : monthPayments) {
            switch (item.status()) {
                case PAID -> {
                    paidCount++;
                    receivedAmountCents += item.amountCents();
                }
                case PENDING -> {
                    pendingCount++;
                    pendingAmountCents += item.amountCents();
                    if (item.overdue()) {
                        overdueCount++;
                        overdueAmountCents += item.amountCents();
                    }
                }
                case CANCELED -> canceledCount++;
            }
        }

        long expectedAmountCents = receivedAmountCents + pendingAmountCents;

        List<PaymentResponse> filtered = monthPayments.stream()
                .filter(item -> matchesFilter(item, statusFilter))
                .toList();

        return new MonthlyBillingSummaryResponse(
                effectiveMonth,
                monthPayments.size(),
                paidCount,
                pendingCount,
                overdueCount,
                canceledCount,
                expectedAmountCents,
                receivedAmountCents,
                pendingAmountCents,
                overdueAmountCents,
                filtered
        );
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> listStudentPayments(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
        LocalDate today = LocalDate.now(clock);
        return paymentRepository.findAllByStudentIdOrderByDueDateDescCreatedAtDesc(studentId)
                .stream()
                .map(p -> PaymentResponse.from(p, today))
                .toList();
    }

    @Transactional
    public PaymentResponse create(CreatePaymentRequest request, AuditActor actor) {
        Student student = studentRepository.findById(request.studentId())
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));
        String referenceMonth = normalizeReferenceMonth(request.referenceMonth());
        String description = NormalizationUtils.trimToNull(request.description());
        if (description == null) {
            throw new IllegalArgumentException("Informe a descrição da cobrança.");
        }

        StudentPayment payment = new StudentPayment();
        payment.setId(UUID.randomUUID());
        payment.setStudent(student);
        payment.setDescription(description);
        payment.setReferenceMonth(referenceMonth);
        payment.setAmountCents(request.amountCents());
        payment.setDueDate(request.dueDate());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod(request.paymentMethod() != null ? request.paymentMethod() : PaymentMethod.PIX);
        payment.setNotes(NormalizationUtils.trimToNull(request.notes()));
        if (actor != null) {
            payment.setCreatedByUserId(actor.userId());
            payment.setCreatedByName(resolveActorDisplayName(actor));
        }

        applyPixCharge(payment);
        return PaymentResponse.from(paymentRepository.save(payment), LocalDate.now(clock));
    }

    @Transactional
    public GenerateMonthlyBillingResponse generateMonthly(
            GenerateMonthlyBillingRequest request,
            AuditActor actor
    ) {
        String effectiveMonth = normalizeReferenceMonth(request != null ? request.referenceMonth() : null);
        boolean dryRun = request != null && Boolean.TRUE.equals(request.dryRun());
        YearMonth ym = YearMonth.parse(effectiveMonth);
        String monthLabel = formatMonthPtBr(ym);

        List<Student> activeStudents = studentRepository.findAllByStatusOrderByFullNameAsc(StudentStatus.ACTIVE);
        Set<UUID> billedStudentIds = new HashSet<>(
                paymentRepository.findBilledStudentIdsByReferenceMonth(effectiveMonth)
        );

        int alreadyBilledCount = 0;
        int missingPlanCount = 0;
        long totalAmountCents = 0L;
        List<Student> eligibleStudents = new ArrayList<>();
        List<GenerateMonthlyBillingResponse.CandidateItem> candidates = new ArrayList<>();

        for (Student student : activeStudents) {
            if (billedStudentIds.contains(student.getId())) {
                alreadyBilledCount++;
                continue;
            }
            if (student.getMonthlyFeeCents() == null || student.getBillingDueDay() == null) {
                missingPlanCount++;
                continue;
            }
            String planName = NormalizationUtils.trimToNull(student.getPlanName());
            if (planName == null) {
                planName = "Plano Mensal";
            }
            int dueDay = Math.min(student.getBillingDueDay(), ym.lengthOfMonth());
            LocalDate dueDate = ym.atDay(dueDay);
            int amountCents = student.getMonthlyFeeCents();

            eligibleStudents.add(student);
            candidates.add(new GenerateMonthlyBillingResponse.CandidateItem(
                    student.getId(),
                    student.getFullName(),
                    planName,
                    amountCents,
                    dueDate
            ));
            totalAmountCents += amountCents;
        }

        if (dryRun || candidates.isEmpty()) {
            return new GenerateMonthlyBillingResponse(
                    effectiveMonth,
                    dryRun,
                    candidates.size(),
                    0,
                    alreadyBilledCount,
                    missingPlanCount,
                    totalAmountCents,
                    candidates,
                    List.of()
            );
        }

        UUID creatorId = actor != null ? actor.userId() : null;
        String creatorName = actor != null ? resolveActorDisplayName(actor) : null;
        List<StudentPayment> toSave = new ArrayList<>(candidates.size());

        for (int i = 0; i < candidates.size(); i++) {
            GenerateMonthlyBillingResponse.CandidateItem candidate = candidates.get(i);
            Student student = eligibleStudents.get(i);
            StudentPayment payment = new StudentPayment();
            payment.setId(UUID.randomUUID());
            payment.setStudent(student);
            payment.setDescription(candidate.planName() + " — " + monthLabel);
            payment.setReferenceMonth(effectiveMonth);
            payment.setAmountCents(candidate.amountCents());
            payment.setDueDate(candidate.dueDate());
            payment.setStatus(PaymentStatus.PENDING);
            payment.setPaymentMethod(PaymentMethod.PIX);
            payment.setCreatedByUserId(creatorId);
            payment.setCreatedByName(creatorName);
            applyPixCharge(payment);
            toSave.add(payment);
        }

        LocalDate today = LocalDate.now(clock);
        List<PaymentResponse> saved = paymentRepository.saveAll(toSave).stream()
                .map(p -> PaymentResponse.from(p, today))
                .toList();

        return new GenerateMonthlyBillingResponse(
                effectiveMonth,
                false,
                candidates.size(),
                saved.size(),
                alreadyBilledCount,
                missingPlanCount,
                totalAmountCents,
                candidates,
                saved
        );
    }

    @Transactional
    public PaymentResponse issueOrRenewPix(UUID paymentId) {
        StudentPayment payment = paymentRepository.findWithStudentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Cobrança não encontrada."));

        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new IllegalArgumentException(
                    "Só é possível emitir ou renovar Pix para cobranças pendentes."
            );
        }

        payment.setPaymentMethod(PaymentMethod.PIX);
        applyPixCharge(payment);
        return PaymentResponse.from(paymentRepository.save(payment), LocalDate.now(clock));
    }

    @Transactional
    public PaymentResponse markPaid(UUID paymentId, MarkPaymentPaidRequest request) {
        StudentPayment payment = paymentRepository.findWithStudentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Cobrança não encontrada."));

        if (payment.getStatus() == PaymentStatus.CANCELED) {
            throw new IllegalArgumentException("Não é possível dar baixa em uma cobrança cancelada.");
        }

        payment.setStatus(PaymentStatus.PAID);
        payment.setPaymentMethod(request.paymentMethod());
        payment.setPaidAt(request.paidAt() != null ? request.paidAt() : Instant.now(clock));
        if (request.notes() != null) {
            payment.setNotes(NormalizationUtils.trimToNull(request.notes()));
        }

        return PaymentResponse.from(paymentRepository.save(payment), LocalDate.now(clock));
    }

    @Transactional
    public PaymentResponse reopen(UUID paymentId) {
        StudentPayment payment = paymentRepository.findWithStudentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Cobrança não encontrada."));
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaidAt(null);
        return PaymentResponse.from(paymentRepository.save(payment), LocalDate.now(clock));
    }

    @Transactional
    public PaymentResponse cancel(UUID paymentId) {
        StudentPayment payment = paymentRepository.findWithStudentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Cobrança não encontrada."));
        payment.setStatus(PaymentStatus.CANCELED);
        payment.setPaidAt(null);
        return PaymentResponse.from(paymentRepository.save(payment), LocalDate.now(clock));
    }

    @Transactional
    public UUID delete(UUID paymentId) {
        StudentPayment payment = paymentRepository.findWithStudentById(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Cobrança não encontrada."));
        UUID studentId = payment.getStudent().getId();
        paymentRepository.delete(payment);
        return studentId;
    }

    private void applyPixCharge(StudentPayment payment) {
        if (payment.getId() == null) {
            payment.setId(UUID.randomUUID());
        }
        PixCodeResult code = pixKeyQrCodeService.generateForPayment(payment.getId(), payment.getAmountCents());
        payment.setPixTxid(code.txid());
        payment.setPixCopyPaste(code.copyPastePayload());
        payment.setPixQrCodeDataUrl(code.qrCodeDataUrl());
    }

    private String normalizeReferenceMonth(String raw) {
        if (raw == null || raw.isBlank()) {
            return YearMonth.now(clock).toString();
        }
        String trimmed = raw.trim();
        try {
            return YearMonth.parse(trimmed).toString();
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Mês de referência inválido (use AAAA-MM).");
        }
    }

    private static String formatMonthPtBr(YearMonth ym) {
        String name = ym.getMonth().getDisplayName(TextStyle.FULL, Locale.forLanguageTag("pt-BR"));
        String capitalized = name.substring(0, 1).toUpperCase(Locale.forLanguageTag("pt-BR")) + name.substring(1);
        return capitalized + "/" + ym.getYear();
    }

    private static boolean matchesFilter(PaymentResponse item, String statusFilter) {
        if (statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)) {
            return true;
        }
        String normalized = statusFilter.trim().toUpperCase(Locale.ROOT);
        if ("OVERDUE".equals(normalized)) {
            return item.overdue();
        }
        try {
            return item.status() == PaymentStatus.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Filtro de status inválido: " + statusFilter);
        }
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
}
