package com.mkstudio.credits;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessionCreditTransactionRepository extends JpaRepository<SessionCreditTransaction, UUID> {

    @EntityGraph(attributePaths = {"sessionPackage"})
    List<SessionCreditTransaction> findTop50ByStudentIdOrderByCreatedAtDesc(UUID studentId);

    @EntityGraph(attributePaths = {"sessionPackage"})
    List<SessionCreditTransaction> findAllBySessionIdOrderByCreatedAtAsc(UUID sessionId);

    @Query("""
            SELECT COALESCE(SUM(t.delta), 0) FROM SessionCreditTransaction t
            WHERE t.student.id = :studentId
              AND t.bucket = com.mkstudio.credits.CreditBucket.MAKEUP
            """)
    int sumMakeupCredits(@Param("studentId") UUID studentId);
}
