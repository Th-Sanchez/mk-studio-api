package com.mkstudio.reminder;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReminderDispatchRepository extends JpaRepository<ReminderDispatch, UUID> {

    boolean existsByIdempotencyKey(String idempotencyKey);

    @EntityGraph(attributePaths = "student")
    @Query("""
            SELECT d
            FROM ReminderDispatch d
            WHERE (:type IS NULL OR d.reminderType = :type)
              AND (:status IS NULL OR d.status = :status)
            """)
    Page<ReminderDispatch> search(
            @Param("type") ReminderType type,
            @Param("status") ReminderDispatchStatus status,
            Pageable pageable
    );
}
