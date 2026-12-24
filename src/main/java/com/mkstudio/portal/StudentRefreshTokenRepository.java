package com.mkstudio.portal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudentRefreshTokenRepository extends JpaRepository<StudentRefreshToken, UUID> {

    Optional<StudentRefreshToken> findByTokenHash(String tokenHash);

    @Modifying
    @Query("""
            UPDATE StudentRefreshToken t
            SET t.revokedAt = :now
            WHERE t.familyId = :familyId
              AND t.revokedAt IS NULL
            """)
    int revokeAllActiveByFamilyId(@Param("familyId") UUID familyId, @Param("now") Instant now);

    @Modifying
    @Query("""
            UPDATE StudentRefreshToken t
            SET t.revokedAt = :now
            WHERE t.student.id = :studentId
              AND t.revokedAt IS NULL
            """)
    int revokeAllActiveByStudentId(@Param("studentId") UUID studentId, @Param("now") Instant now);
}
