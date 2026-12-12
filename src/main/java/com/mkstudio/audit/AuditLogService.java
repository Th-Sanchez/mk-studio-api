package com.mkstudio.audit;

import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.student.dto.PagedResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private static final int MAX_EMAIL_LENGTH = 160;
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_IP_LENGTH = 64;
    private static final int MAX_USER_AGENT_LENGTH = 300;
    private static final int MAX_DETAILS_LENGTH = 500;

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional
    public void record(
            AuditAction action,
            UUID studentId,
            UUID anamnesisId,
            AuditActor actor,
            String details
    ) {
        AuditLog entry = new AuditLog();
        entry.setAction(action);
        entry.setStudentId(studentId);
        entry.setAnamnesisId(anamnesisId);

        if (actor != null) {
            entry.setActorUserId(actor.userId());
            entry.setActorEmail(truncate(NormalizationUtils.trimToNull(actor.email()), MAX_EMAIL_LENGTH));
            entry.setActorName(truncate(NormalizationUtils.trimToNull(actor.name()), MAX_NAME_LENGTH));
            entry.setActorIp(truncate(NormalizationUtils.trimToNull(actor.ip()), MAX_IP_LENGTH));
            entry.setActorUserAgent(
                    truncate(NormalizationUtils.trimToNull(actor.userAgent()), MAX_USER_AGENT_LENGTH)
            );
        }

        entry.setDetails(truncate(NormalizationUtils.trimToNull(details), MAX_DETAILS_LENGTH));
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AuditLogResponse> list(UUID studentId, AuditAction action, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));

        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<AuditLogResponse> mapped = auditLogRepository
                .search(studentId, action, pageable)
                .map(AuditLogResponse::from);

        return PagedResponse.from(mapped);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
