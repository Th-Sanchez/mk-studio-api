package com.mkstudio.audit;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    @Query("""
            SELECT a
            FROM AuditLog a
            WHERE (:studentId IS NULL OR a.studentId = :studentId)
              AND (:action IS NULL OR a.action = :action)
            """)
    Page<AuditLog> search(
            @Param("studentId") UUID studentId,
            @Param("action") AuditAction action,
            Pageable pageable
    );
}
