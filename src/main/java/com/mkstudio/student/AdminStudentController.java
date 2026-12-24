package com.mkstudio.student;

import com.mkstudio.audit.AuditAction;
import com.mkstudio.audit.AuditActor;
import com.mkstudio.audit.AuditLogService;
import com.mkstudio.security.ClientIpResolver;
import com.mkstudio.student.dto.AnamnesisHistoryItemResponse;
import com.mkstudio.student.dto.CreateReassessmentRequest;
import com.mkstudio.student.dto.PagedResponse;
import com.mkstudio.student.dto.ReassessmentDueStudentResponse;
import com.mkstudio.student.dto.StudentDataExportResponse;
import com.mkstudio.student.dto.StudentDataExportResult;
import com.mkstudio.student.dto.StudentDetailResponse;
import com.mkstudio.student.dto.StudentListItemResponse;
import com.mkstudio.student.dto.StudentPdfResult;
import com.mkstudio.student.dto.StudentSummaryCountsResponse;
import com.mkstudio.student.dto.UpdateAssessmentRequest;
import com.mkstudio.student.dto.UpdateCommunicationsOptInRequest;
import com.mkstudio.student.dto.UpdateStudentBillingPlanRequest;
import com.mkstudio.student.dto.UpdateStudentRequest;
import com.mkstudio.student.dto.UpdateStudentStatusRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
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
@RequestMapping("/api/admin/students")
public class AdminStudentController {

    private final StudentService studentService;
    private final AuditLogService auditLogService;
    private final ClientIpResolver clientIpResolver;

    public AdminStudentController(
            StudentService studentService,
            AuditLogService auditLogService,
            ClientIpResolver clientIpResolver
    ) {
        this.studentService = studentService;
        this.auditLogService = auditLogService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/summary")
    public StudentSummaryCountsResponse getSummary() {
        return studentService.getSummary();
    }

    @GetMapping("/reassessments-due")
    public List<ReassessmentDueStudentResponse> listReassessmentsDue(
            @RequestParam(required = false) Integer days
    ) {
        return studentService.listReassessmentsDue(days);
    }

    @GetMapping
    public PagedResponse<StudentListItemResponse> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) StudentStatus status,
            @RequestParam(defaultValue = "false") boolean onlyHealthAlerts,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return studentService.list(search, status, onlyHealthAlerts, page, size);
    }

    @GetMapping("/{id}")
    public StudentDetailResponse getDetail(
            @PathVariable UUID id,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse detail = studentService.getDetail(id);
        auditLogService.record(AuditAction.STUDENT_VIEWED, id, null, actor(authentication, httpRequest), null);
        return detail;
    }

    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> exportPdf(
            @PathVariable UUID id,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentPdfResult pdf = studentService.exportPdf(id);
        auditLogService.record(
                AuditAction.STUDENT_PDF_EXPORTED,
                id,
                null,
                actor(authentication, httpRequest),
                "filename=" + pdf.filename()
        );
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(pdf.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(pdf.content());
    }

    @GetMapping(value = "/{id}/export", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<StudentDataExportResponse> exportData(
            @PathVariable UUID id,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDataExportResult exportResult = studentService.exportStudentData(id);
        auditLogService.record(
                AuditAction.STUDENT_DATA_EXPORTED,
                id,
                null,
                actor(authentication, httpRequest),
                "filename=" + exportResult.filename()
        );
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(exportResult.filename(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(exportResult.payload());
    }

    @PutMapping("/{id}")
    public StudentDetailResponse updateStudent(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStudentRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse updated = studentService.updateStudent(id, request);
        auditLogService.record(
                AuditAction.STUDENT_UPDATED,
                id,
                null,
                actor(authentication, httpRequest),
                "status=" + request.status()
        );
        return updated;
    }

    @GetMapping("/{id}/anamnesis")
    public List<AnamnesisHistoryItemResponse> listAnamnesisHistory(@PathVariable UUID id) {
        return studentService.listAnamnesisHistory(id);
    }

    @PostMapping("/{id}/anamnesis")
    @ResponseStatus(HttpStatus.CREATED)
    public StudentDetailResponse createReassessment(
            @PathVariable UUID id,
            @Valid @RequestBody CreateReassessmentRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse created = studentService.createReassessment(id, request);
        UUID anamnesisId = created.latestAnamnesis() == null ? null : created.latestAnamnesis().id();
        auditLogService.record(
                AuditAction.REASSESSMENT_CREATED,
                id,
                anamnesisId,
                actor(authentication, httpRequest),
                null
        );
        return created;
    }

    @PutMapping("/{id}/anamnesis/{anamnesisId}/assessment")
    public StudentDetailResponse updateAssessment(
            @PathVariable UUID id,
            @PathVariable UUID anamnesisId,
            @Valid @RequestBody UpdateAssessmentRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse updated = studentService.updateAssessment(id, anamnesisId, request);
        auditLogService.record(
                AuditAction.ASSESSMENT_UPDATED,
                id,
                anamnesisId,
                actor(authentication, httpRequest),
                null
        );
        return updated;
    }

    @PatchMapping("/{id}/status")
    public StudentDetailResponse updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStudentStatusRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse updated = studentService.updateStatus(id, request.status());
        auditLogService.record(
                AuditAction.STUDENT_STATUS_UPDATED,
                id,
                null,
                actor(authentication, httpRequest),
                "status=" + request.status()
        );
        return updated;
    }

    @PatchMapping("/{id}/billing-plan")
    public StudentDetailResponse updateBillingPlan(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStudentBillingPlanRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse updated = studentService.updateBillingPlan(id, request);
        String details = updated.monthlyFeeCents() != null
                ? "billingPlan=" + updated.planName() + ":" + updated.monthlyFeeCents() + ":day=" + updated.billingDueDay()
                : "billingPlan=cleared";
        auditLogService.record(
                AuditAction.STUDENT_UPDATED,
                id,
                null,
                actor(authentication, httpRequest),
                details
        );
        return updated;
    }

    @PatchMapping("/{id}/communications-opt-in")
    public StudentDetailResponse updateCommunicationsOptIn(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCommunicationsOptInRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        StudentDetailResponse updated = studentService.updateCommunicationsOptIn(id, request.optIn());
        auditLogService.record(
                AuditAction.COMMUNICATIONS_OPT_IN_UPDATED,
                id,
                null,
                actor(authentication, httpRequest),
                "communicationsOptIn=" + request.optIn()
        );
        return updated;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteStudent(
            @PathVariable UUID id,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        studentService.deleteStudent(id);
        auditLogService.record(AuditAction.STUDENT_DELETED, id, null, actor(authentication, httpRequest), null);
    }

    private AuditActor actor(Authentication authentication, HttpServletRequest request) {
        return AuditActor.from(
                authentication,
                clientIpResolver.resolve(request),
                request.getHeader("User-Agent")
        );
    }
}
