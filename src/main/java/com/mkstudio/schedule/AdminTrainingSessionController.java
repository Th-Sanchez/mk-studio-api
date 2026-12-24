package com.mkstudio.schedule;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.schedule.dto.CreateRecurringSessionsRequest;
import com.mkstudio.schedule.dto.CreateTrainingSessionRequest;
import com.mkstudio.schedule.dto.RecurringSessionsResponse;
import com.mkstudio.schedule.dto.SeriesCancellationResponse;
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

    @PostMapping("/recurring")
    @ResponseStatus(HttpStatus.CREATED)
    public RecurringSessionsResponse createRecurring(
            @Valid @RequestBody CreateRecurringSessionsRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = actor(authentication, httpRequest);
        RecurringSessionsResponse created = sessionService.createRecurring(request, actor);
        auditLogService.record(
                AuditAction.SESSION_CREATED,
                request.studentId(),
                null,
                actor,
                "recurrenceGroupId=" + created.recurrenceGroupId()
                        + "; createdCount=" + created.createdCount()
                        + "; skippedCount=" + created.skippedCount()
        );
        return created;
    }

    @PostMapping("/{sessionId}/cancel-future")
    public SeriesCancellationResponse cancelFuture(
            @PathVariable UUID sessionId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        TrainingSessionService.CancelSeriesResult result = sessionService.cancelFutureSeries(sessionId);
        auditLogService.record(
                AuditAction.SESSION_ATTENDANCE_UPDATED,
                result.studentId(),
                null,
                actor(authentication, httpRequest),
                "sessionId=" + sessionId
                        + "; recurrenceGroupId=" + result.response().recurrenceGroupId()
                        + "; scope=FUTURE; canceledCount=" + result.response().canceledCount()
                        + "; status=CANCELED"
        );
        return result.response();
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
        AuditActor actor = actor(authentication, httpRequest);
        TrainingSessionResponse updated = sessionService.updateAttendance(sessionId, request, actor);
        auditLogService.record(
                AuditAction.SESSION_ATTENDANCE_UPDATED,
                updated.studentId(),
                null,
                actor,
                "sessionId=" + sessionId + "; status=" + updated.status()
        );
        return updated;
    }

    @DeleteMapping("/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID sessionId,
            @RequestParam(defaultValue = "SINGLE") SessionMutationScope scope,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        TrainingSessionService.DeleteSessionResult result = sessionService.delete(sessionId, scope);
        auditLogService.record(
                AuditAction.SESSION_DELETED,
                result.studentId(),
                null,
                actor(authentication, httpRequest),
                "sessionId=" + sessionId
                        + "; recurrenceGroupId=" + result.recurrenceGroupId()
                        + "; scope=" + scope
                        + "; deletedCount=" + result.deletedCount()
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
