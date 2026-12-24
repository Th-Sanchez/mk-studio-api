package com.mkstudio.billing;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentPaymentRepository extends JpaRepository<StudentPayment, UUID> {

    @EntityGraph(attributePaths = "student")
    List<StudentPayment> findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc(String referenceMonth);

    List<StudentPayment> findAllByReferenceMonthBetweenOrderByReferenceMonthAsc(
            String fromMonth,
            String toMonth
    );

    @EntityGraph(attributePaths = "student")
    List<StudentPayment> findAllByStudentIdOrderByDueDateDescCreatedAtDesc(UUID studentId);

    @EntityGraph(attributePaths = "student")
    Optional<StudentPayment> findWithStudentById(UUID id);

    @EntityGraph(attributePaths = "student")
    List<StudentPayment> findAllByDueDateAndStatusOrderByCreatedAtAsc(
            LocalDate dueDate,
            PaymentStatus status
    );

    @Query("""
            SELECT DISTINCT p.student.id
            FROM StudentPayment p
            WHERE p.referenceMonth = :referenceMonth
              AND p.status <> com.mkstudio.billing.PaymentStatus.CANCELED
            """)
    List<UUID> findBilledStudentIdsByReferenceMonth(@Param("referenceMonth") String referenceMonth);
}
