package com.mkstudio.billing;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.billing.dto.CreatePaymentRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingRequest;
import com.mkstudio.billing.dto.GenerateMonthlyBillingResponse;
import com.mkstudio.billing.dto.MarkPaymentPaidRequest;
import com.mkstudio.billing.dto.MonthlyBillingSummaryResponse;
import com.mkstudio.billing.dto.PaymentResponse;
import com.mkstudio.billing.pix.PixKeyQrCodeService;
import com.mkstudio.billing.pix.StudioPixSettingsRequest;
import com.mkstudio.billing.pix.StudioPixSettingsResponse;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/payments")
public class AdminBillingController {

    private final BillingService billingService;
    private final PixKeyQrCodeService pixKeyQrCodeService;
    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;

    public AdminBillingController(
            BillingService billingService,
            PixKeyQrCodeService pixKeyQrCodeService,
            AuditLogService auditLogService,
            ClientIpResolver clientIpResolver
    ) {
        this.billingService = billingService;
        this.pixKeyQrCodeService = pixKeyQrCodeService;
        this.auditLogService = auditLogService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/pix-settings")
    public StudioPixSettingsResponse getPixSettings() {
        return pixKeyQrCodeService.getSettings();
    }

    @PutMapping("/pix-settings")
    public StudioPixSettingsResponse updatePixSettings(
            @Valid @RequestBody StudioPixSettingsRequest request
    ) {
        return pixKeyQrCodeService.updateSettings(request);
    }

    @GetMapping
    public MonthlyBillingSummaryResponse getMonthlyBilling(
            @RequestParam(required = false) String referenceMonth,
            @RequestParam(required = false) UUID studentId,
            @RequestParam(required = false) String status
    ) {
        return billingService.getMonthlyBilling(referenceMonth, studentId, status);
    }

    @GetMapping("/students/{studentId}")
    public List<PaymentResponse> listStudentPayments(@PathVariable UUID studentId) {
        return billingService.listStudentPayments(studentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse create(
            @Valid @RequestBody CreatePaymentRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = actor(authentication, httpRequest);
        PaymentResponse created = billingService.create(request, actor);
        auditLogService.record(
                AuditAction.PAYMENT_CREATED,
                created.studentId(),
                null,
                actor,
                "paymentId=" + created.id() + "; amountCents=" + created.amountCents()
        );
        return created;
    }

    @PostMapping("/generate-monthly")
    public GenerateMonthlyBillingResponse generateMonthly(
            @RequestBody(required = false) GenerateMonthlyBillingRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = actor(authentication, httpRequest);
        GenerateMonthlyBillingResponse response = billingService.generateMonthly(
                request != null ? request : new GenerateMonthlyBillingRequest(null, false),
                actor
        );
        if (!response.dryRun() && !response.generatedPayments().isEmpty()) {
            for (PaymentResponse payment : response.generatedPayments()) {
                auditLogService.record(
                        AuditAction.PAYMENT_CREATED,
                        payment.studentId(),
                        null,
                        actor,
                        "paymentId=" + payment.id()
                                + "; amountCents=" + payment.amountCents()
                                + "; batchMonth=" + response.referenceMonth()
                );
            }
        }
        return response;
    }

    @PostMapping("/{paymentId}/pix")
    public PaymentResponse issuePix(
            @PathVariable UUID paymentId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        PaymentResponse updated = billingService.issueOrRenewPix(paymentId);
        auditLogService.record(
                AuditAction.PAYMENT_PIX_ISSUED,
                updated.studentId(),
                null,
                actor(authentication, httpRequest),
                "paymentId=" + paymentId + "; txid=" + updated.pixTxid()
        );
        return updated;
    }

    @PatchMapping("/{paymentId}/pay")
    public PaymentResponse markPaid(
            @PathVariable UUID paymentId,
            @Valid @RequestBody MarkPaymentPaidRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        PaymentResponse paid = billingService.markPaid(paymentId, request);
        auditLogService.record(
                AuditAction.PAYMENT_MARKED_PAID,
                paid.studentId(),
                null,
                actor(authentication, httpRequest),
                "paymentId=" + paymentId + "; method=" + paid.paymentMethod()
        );
        return paid;
    }

    @PatchMapping("/{paymentId}/reopen")
    public PaymentResponse reopen(
            @PathVariable UUID paymentId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        PaymentResponse reopened = billingService.reopen(paymentId);
        auditLogService.record(
                AuditAction.PAYMENT_UPDATED,
                reopened.studentId(),
                null,
                actor(authentication, httpRequest),
                "paymentId=" + paymentId + "; status=PENDING"
        );
        return reopened;
    }

    @PatchMapping("/{paymentId}/cancel")
    public PaymentResponse cancel(
            @PathVariable UUID paymentId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        PaymentResponse canceled = billingService.cancel(paymentId);
        auditLogService.record(
                AuditAction.PAYMENT_CANCELED,
                canceled.studentId(),
                null,
                actor(authentication, httpRequest),
                "paymentId=" + paymentId
        );
        return canceled;
    }

    @DeleteMapping("/{paymentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID paymentId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        UUID studentId = billingService.delete(paymentId);
        auditLogService.record(
                AuditAction.PAYMENT_DELETED,
                studentId,
                null,
                actor(authentication, httpRequest),
                "paymentId=" + paymentId
        );
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest httpRequest) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
    }
}
