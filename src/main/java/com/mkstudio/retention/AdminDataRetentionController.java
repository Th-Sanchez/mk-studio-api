package com.mkstudio.retention;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.retention.dto.RetentionExecutionResponse;
import com.mkstudio.retention.dto.RetentionPreviewResponse;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/retention")
public class AdminDataRetentionController {

    private final DataRetentionService dataRetentionService;
    private final ClientIpResolver clientIpResolver;

    public AdminDataRetentionController(
            DataRetentionService dataRetentionService,
            ClientIpResolver clientIpResolver
    ) {
        this.dataRetentionService = dataRetentionService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/preview")
    public RetentionPreviewResponse preview() {
        return dataRetentionService.preview();
    }

    @PostMapping("/execute")
    public RetentionExecutionResponse execute(
            @RequestParam(defaultValue = "true") boolean dryRun,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = AuditActor.from(
                authentication,
                clientIpResolver.resolve(httpRequest),
                httpRequest.getHeader("User-Agent")
        );
        return dataRetentionService.execute(dryRun, actor);
    }
}
