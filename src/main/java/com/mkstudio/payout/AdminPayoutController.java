package com.mkstudio.payout;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.payout.dto.CloseInstructorPayoutRequest;
import com.mkstudio.payout.dto.InstructorPayoutSummaryResponse;
import com.mkstudio.payout.dto.MonthlyPayoutOverviewResponse;
import com.mkstudio.payout.dto.PayoutClosingResponse;
import com.mkstudio.payout.dto.UpdatePayoutRuleRequest;
import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.user.dto.UserSummaryResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.text.Normalizer;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/admin/payouts")
public class AdminPayoutController {

    private final InstructorPayoutService payoutService;
    private final InstructorPayoutExportService exportService;
    private final ClientIpResolver clientIpResolver;

    public AdminPayoutController(
            InstructorPayoutService payoutService,
            InstructorPayoutExportService exportService,
            ClientIpResolver clientIpResolver
    ) {
        this.payoutService = payoutService;
        this.exportService = exportService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/monthly")
    public MonthlyPayoutOverviewResponse getMonthlyOverview(
            @RequestParam(required = false) String month
    ) {
        return payoutService.getMonthlyOverview(month);
    }

    @PutMapping("/instructors/{instructorId}/rule")
    public UserSummaryResponse updateRule(
            @PathVariable UUID instructorId,
            @Valid @RequestBody UpdatePayoutRuleRequest request
    ) {
        return payoutService.updatePayoutRule(instructorId, request);
    }

    @PostMapping("/closings")
    @ResponseStatus(HttpStatus.CREATED)
    public PayoutClosingResponse closeMonth(
            @Valid @RequestBody CloseInstructorPayoutRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return payoutService.closeMonth(request, actor(authentication, httpRequest));
    }

    @PatchMapping("/closings/{closingId}/pay")
    public PayoutClosingResponse markPaid(
            @PathVariable UUID closingId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return payoutService.markPaid(closingId, actor(authentication, httpRequest));
    }

    @DeleteMapping("/closings/{closingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reopenClosing(@PathVariable UUID closingId) {
        payoutService.reopenClosing(closingId);
    }

    @GetMapping("/instructors/{instructorId}/export.csv")
    public ResponseEntity<byte[]> exportCsv(
            @PathVariable UUID instructorId,
            @RequestParam(required = false) String month
    ) {
        MonthlyPayoutOverviewResponse overview = payoutService.getMonthlyOverview(month);
        InstructorPayoutSummaryResponse statement = payoutService.getInstructorMonthlyStatement(
                instructorId, overview.referenceMonth()
        );
        byte[] csv = exportService.toCsv(overview.referenceMonth(), statement);
        String filename = buildFilename(statement.instructorName(), overview.referenceMonth(), "csv");

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(csv);
    }

    @GetMapping("/instructors/{instructorId}/export.pdf")
    public ResponseEntity<byte[]> exportPdf(
            @PathVariable UUID instructorId,
            @RequestParam(required = false) String month
    ) {
        MonthlyPayoutOverviewResponse overview = payoutService.getMonthlyOverview(month);
        InstructorPayoutSummaryResponse statement = payoutService.getInstructorMonthlyStatement(
                instructorId, overview.referenceMonth()
        );
        byte[] pdf = exportService.toPdf(overview.referenceMonth(), statement);
        String filename = buildFilename(statement.instructorName(), overview.referenceMonth(), "pdf");

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(pdf);
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest httpRequest) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
    }

    private static String buildFilename(String name, String refMonth, String ext) {
        String slug = Normalizer.normalize(name == null ? "instrutor" : name, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isEmpty()) slug = "instrutor";
        return "repasse-" + slug + "-" + refMonth + "." + ext;
    }
}
