package com.mkstudio.portal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentAuthChallengeRepository extends JpaRepository<StudentAuthChallenge, UUID> {

    Optional<StudentAuthChallenge> findFirstByStudent_IdAndConsumedAtIsNullOrderByCreatedAtDesc(UUID studentId);

    Optional<StudentAuthChallenge> findByMagicTokenHash(String magicTokenHash);

    @Modifying
    @Query("""
            UPDATE StudentAuthChallenge c
            SET c.consumedAt = :now
            WHERE c.student.id = :studentId
              AND c.consumedAt IS NULL
            """)
    int markAllUnconsumedByStudentId(@Param("studentId") UUID studentId, @Param("now") Instant now);
}
