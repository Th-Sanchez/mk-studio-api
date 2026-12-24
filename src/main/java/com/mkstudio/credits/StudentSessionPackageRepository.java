package com.mkstudio.credits;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentSessionPackageRepository extends JpaRepository<StudentSessionPackage, UUID> {

    List<StudentSessionPackage> findAllByStudentIdOrderByCreatedAtDesc(UUID studentId);

    Optional<StudentSessionPackage> findByIdAndStudentId(UUID id, UUID studentId);

    List<StudentSessionPackage> findAllByStudentIdAndStatus(UUID studentId, SessionPackageStatus status);

    @Query("""
            SELECT p FROM StudentSessionPackage p
            WHERE p.student.id = :studentId
              AND p.status = com.mkstudio.credits.SessionPackageStatus.ACTIVE
              AND p.remainingCredits > 0
              AND (p.expiresAt IS NULL OR p.expiresAt >= :today)
            ORDER BY CASE WHEN p.expiresAt IS NULL THEN 1 ELSE 0 END ASC,
                     p.expiresAt ASC,
                     p.createdAt ASC
            """)
    List<StudentSessionPackage> findConsumablePackages(
            @Param("studentId") UUID studentId,
            @Param("today") LocalDate today
    );
}
