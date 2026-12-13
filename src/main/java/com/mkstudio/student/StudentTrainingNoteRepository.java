package com.mkstudio.student;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentTrainingNoteRepository extends JpaRepository<StudentTrainingNote, UUID> {

    List<StudentTrainingNote> findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(UUID studentId);

    Optional<StudentTrainingNote> findByIdAndStudentId(UUID id, UUID studentId);
}
