package com.mkstudio.schedule;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.schedule.dto.CreateTrainingSessionRequest;
import com.mkstudio.schedule.dto.StudentAttendanceSummaryResponse;
import com.mkstudio.schedule.dto.TrainingSessionResponse;
import com.mkstudio.schedule.dto.UpdateAttendanceRequest;
import com.mkstudio.schedule.dto.UpdateTrainingSessionRequest;
import com.mkstudio.security.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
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
@RequestMapping("/api/admin/sessions")
public class AdminTrainingSessionController {

    private final TrainingSessionService sessionService;
    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;

    public AdminTrainingSessionController(
            TrainingSessionService sessionService,
            AuditLogService auditLogService,
            ClientIpResolver clientIpResolver
    ) {
        this.sessionService = sessionService;
        this.auditLogService = auditLogService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public List<TrainingSessionResponse> listRange(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) UUID studentId,
            @RequestParam(required = false) TrainingSessionStatus status
    ) {
        return sessionService.listRange(from, to, studentId, status);
    }

    @GetMapping("/students/{studentId}")
    public StudentAttendanceSummaryResponse getStudentAttendance(@PathVariable UUID studentId) {
        return sessionService.getStudentAttendance(studentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrainingSessionResponse create(
            @Valid @RequestBody CreateTrainingSessionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = actor(authentication, httpRequest);
        TrainingSessionResponse created = sessionService.create(request, actor);
        auditLogService.record(
                AuditAction.SESSION_CREATED,
                created.studentId(),
                null,
                actor,
                "sessionId=" + created.id() + "; date=" + created.sessionDate()
        );
        return created;
    }

    @PutMapping("/{sessionId}")
    public TrainingSessionResponse update(
            @PathVariable UUID sessionId,
            @Valid @RequestBody UpdateTrainingSessionRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        TrainingSessionResponse updated = sessionService.update(sessionId, request);
        auditLogService.record(
                AuditAction.SESSION_UPDATED,
                updated.studentId(),
                null,
                actor(authentication, httpRequest),
                "sessionId=" + sessionId + "; date=" + updated.sessionDate()
        );
        return updated;
    }

    @PatchMapping("/{sessionId}/attendance")
    public TrainingSessionResponse updateAttendance(
            @PathVariable UUID sessionId,
            @Valid @RequestBody UpdateAttendanceRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        TrainingSessionResponse updated = sessionService.updateAttendance(sessionId, request);
        auditLogService.record(
                AuditAction.SESSION_ATTENDANCE_UPDATED,
                updated.studentId(),
                null,
                actor(authentication, httpRequest),
                "sessionId=" + sessionId + "; status=" + updated.status()
        );
        return updated;
    }

    @DeleteMapping("/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID sessionId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        UUID studentId = sessionService.delete(sessionId);
        auditLogService.record(
                AuditAction.SESSION_DELETED,
                studentId,
                null,
                actor(authentication, httpRequest),
                "sessionId=" + sessionId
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
