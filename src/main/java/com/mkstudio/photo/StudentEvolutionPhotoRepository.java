package com.mkstudio.photo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudentEvolutionPhotoRepository extends JpaRepository<StudentEvolutionPhoto, UUID> {

    List<StudentEvolutionPhoto> findAllByStudentIdOrderByTakenDateDescCreatedAtDesc(UUID studentId);

    Optional<StudentEvolutionPhoto> findByIdAndStudentId(UUID id, UUID studentId);
}
