package com.mkstudio.schedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TrainingSessionRepository extends JpaRepository<TrainingSession, UUID> {

    @EntityGraph(attributePaths = "student")
    List<TrainingSession> findAllBySessionDateBetweenOrderBySessionDateAscStartTimeAsc(
            LocalDate from,
            LocalDate to
    );

    @EntityGraph(attributePaths = "student")
    List<TrainingSession> findAllByStudentIdOrderBySessionDateDescStartTimeDesc(UUID studentId);

    @EntityGraph(attributePaths = "student")
    Optional<TrainingSession> findWithStudentById(UUID id);

    Optional<TrainingSession> findByIdAndStudentId(UUID id, UUID studentId);

    @Query("""
            SELECT COUNT(s) > 0
            FROM TrainingSession s
            WHERE s.student.id = :studentId
              AND s.sessionDate = :sessionDate
              AND s.status <> com.mkstudio.schedule.TrainingSessionStatus.CANCELED
              AND s.startTime < :endTime
              AND s.endTime > :startTime
              AND (:excludeId IS NULL OR s.id <> :excludeId)
            """)
    boolean existsOverlappingActiveSession(
            @Param("studentId") UUID studentId,
            @Param("sessionDate") LocalDate sessionDate,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime,
            @Param("excludeId") UUID excludeId
    );

    @Query("""
            SELECT DISTINCT s.sessionDate
            FROM TrainingSession s
            WHERE s.student.id = :studentId
              AND s.sessionDate BETWEEN :from AND :to
              AND s.status <> com.mkstudio.schedule.TrainingSessionStatus.CANCELED
              AND s.startTime < :endTime
              AND s.endTime > :startTime
            ORDER BY s.sessionDate ASC
            """)
    List<LocalDate> findOverlappingActiveDates(
            @Param("studentId") UUID studentId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("startTime") LocalTime startTime,
            @Param("endTime") LocalTime endTime
    );

    @EntityGraph(attributePaths = "student")
    List<TrainingSession> findAllByRecurrenceGroupIdAndSessionDateGreaterThanEqualOrderBySessionDateAscStartTimeAsc(
            UUID recurrenceGroupId,
            LocalDate fromDate
    );
}
