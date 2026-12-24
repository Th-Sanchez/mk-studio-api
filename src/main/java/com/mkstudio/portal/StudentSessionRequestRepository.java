package com.mkstudio.portal;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentSessionRequestRepository extends JpaRepository<StudentSessionRequest, UUID> {

    @EntityGraph(attributePaths = "session")
    List<StudentSessionRequest> findAllByStudent_IdOrderByCreatedAtDesc(UUID studentId);

    boolean existsBySession_IdAndStudent_IdAndStatus(
            UUID sessionId,
            UUID studentId,
            StudentSessionRequestStatus status
    );

    List<StudentSessionRequest> findAllBySession_IdOrderByCreatedAtAsc(UUID sessionId);
}
