package com.mkstudio.billing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentPaymentRepository extends JpaRepository<StudentPayment, UUID> {

    @EntityGraph(attributePaths = "student")
    List<StudentPayment> findAllByReferenceMonthOrderByDueDateAscCreatedAtAsc(String referenceMonth);

    @EntityGraph(attributePaths = "student")
    List<StudentPayment> findAllByStudentIdOrderByDueDateDescCreatedAtDesc(UUID studentId);

    @EntityGraph(attributePaths = "student")
    Optional<StudentPayment> findWithStudentById(UUID id);
}
