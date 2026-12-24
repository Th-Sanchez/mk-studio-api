package com.mkstudio.payout;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstructorPayoutClosingRepository extends JpaRepository<InstructorPayoutClosing, UUID> {

    @EntityGraph(attributePaths = "instructor")
    List<InstructorPayoutClosing> findAllByReferenceMonthOrderByInstructorNameAsc(String referenceMonth);

    @EntityGraph(attributePaths = "instructor")
    Optional<InstructorPayoutClosing> findByInstructorIdAndReferenceMonth(UUID instructorId, String referenceMonth);
}
