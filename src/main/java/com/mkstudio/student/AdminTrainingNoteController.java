package com.mkstudio.student;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.student.dto.TrainingNoteRequest;
import com.mkstudio.student.dto.TrainingNoteResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/students/{studentId}/training-notes")
public class AdminTrainingNoteController {

    private final StudentTrainingNoteService trainingNoteService;
    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;

    public AdminTrainingNoteController(
            StudentTrainingNoteService trainingNoteService,
            AuditLogService auditLogService,
            ClientIpResolver clientIpResolver
    ) {
        this.trainingNoteService = trainingNoteService;
        this.auditLogService = auditLogService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping
    public List<TrainingNoteResponse> list(@PathVariable UUID studentId) {
        return trainingNoteService.list(studentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TrainingNoteResponse create(
            @PathVariable UUID studentId,
            @Valid @RequestBody TrainingNoteRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        AuditActor actor = actor(authentication, httpRequest);
        TrainingNoteResponse created = trainingNoteService.create(studentId, request, actor);
        auditLogService.record(
                AuditAction.TRAINING_NOTE_CREATED,
                studentId,
                null,
                actor,
                "noteId=" + created.id() + "; category=" + created.category()
        );
        return created;
    }

    @PutMapping("/{noteId}")
    public TrainingNoteResponse update(
            @PathVariable UUID studentId,
            @PathVariable UUID noteId,
            @Valid @RequestBody TrainingNoteRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        TrainingNoteResponse updated = trainingNoteService.update(studentId, noteId, request);
        auditLogService.record(
                AuditAction.TRAINING_NOTE_UPDATED,
                studentId,
                null,
                actor(authentication, httpRequest),
                "noteId=" + noteId + "; category=" + updated.category()
        );
        return updated;
    }

    @DeleteMapping("/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @PathVariable UUID studentId,
            @PathVariable UUID noteId,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        trainingNoteService.delete(studentId, noteId);
        auditLogService.record(
                AuditAction.TRAINING_NOTE_DELETED,
                studentId,
                null,
                actor(authentication, httpRequest),
                "noteId=" + noteId
        );
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest request) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );
    }
}
