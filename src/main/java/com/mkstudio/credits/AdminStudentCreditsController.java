package com.mkstudio.credits;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.credits.dto.AdjustCreditsRequest;
import com.mkstudio.credits.dto.CreateSessionPackageRequest;
import com.mkstudio.credits.dto.SessionPackageResponse;
import com.mkstudio.credits.dto.StudentCreditsSummaryResponse;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/students/{studentId}")
public class AdminStudentCreditsController {

    private final SessionCreditService creditService;
    private final ClientIpResolver clientIpResolver;

    public AdminStudentCreditsController(
            SessionCreditService creditService,
            ClientIpResolver clientIpResolver
    ) {
        this.creditService = creditService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/credits")
    public StudentCreditsSummaryResponse getCredits(@PathVariable UUID studentId) {
        return creditService.getStudentCreditsSummary(studentId);
    }

    @PostMapping("/packages")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionPackageResponse createPackage(
            @PathVariable UUID studentId,
            @Valid @RequestBody CreateSessionPackageRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return creditService.createPackage(studentId, request, actor(authentication, httpRequest));
    }

    @PatchMapping("/packages/{packageId}/cancel")
    public SessionPackageResponse cancelPackage(
            @PathVariable UUID studentId,
            @PathVariable UUID packageId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return creditService.cancelPackage(studentId, packageId, actor(authentication, httpRequest));
    }

    @PostMapping("/credits/adjust")
    public StudentCreditsSummaryResponse adjustCredits(
            @PathVariable UUID studentId,
            @Valid @RequestBody AdjustCreditsRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        return creditService.adjustMakeupCredits(studentId, request, actor(authentication, httpRequest));
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest httpRequest) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
    }
}
