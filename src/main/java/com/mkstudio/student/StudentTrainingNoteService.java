package com.mkstudio.student;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.dto.TrainingNoteRequest;
import com.mkstudio.student.dto.TrainingNoteResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentTrainingNoteService {

    private static final int MAX_CREATOR_NAME_LENGTH = 120;

    private final StudentRepository studentRepository;
    private final StudentTrainingNoteRepository trainingNoteRepository;

    public StudentTrainingNoteService(
            StudentRepository studentRepository,
            StudentTrainingNoteRepository trainingNoteRepository
    ) {
        this.studentRepository = studentRepository;
        this.trainingNoteRepository = trainingNoteRepository;
    }

    @Transactional(readOnly = true)
    public List<TrainingNoteResponse> list(UUID studentId) {
        ensureStudentExists(studentId);
        return trainingNoteRepository.findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(studentId)
                .stream()
                .map(TrainingNoteResponse::from)
                .toList();
    }

    @Transactional
    public TrainingNoteResponse create(UUID studentId, TrainingNoteRequest request, AuditActor actor) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Aluno não encontrado."));

        StudentTrainingNote note = new StudentTrainingNote();
        note.setStudent(student);
        note.setSessionDate(request.sessionDate());
        note.setCategory(request.category());
        note.setTitle(requireTrimmed(request.title(), "Informe um título para a anotação."));
        note.setNotes(requireTrimmed(request.notes(), "Descreva os detalhes do treino ou observação."));

        if (actor != null) {
            note.setCreatedByUserId(actor.userId());
            String creatorName = NormalizationUtils.trimToNull(actor.name());
            if (creatorName == null) {
                creatorName = NormalizationUtils.trimToNull(actor.email());
            }
            note.setCreatedByName(truncate(creatorName, MAX_CREATOR_NAME_LENGTH));
        }

        StudentTrainingNote saved = trainingNoteRepository.save(note);
        return TrainingNoteResponse.from(saved);
    }

    @Transactional
    public TrainingNoteResponse update(UUID studentId, UUID noteId, TrainingNoteRequest request) {
        StudentTrainingNote note = trainingNoteRepository.findByIdAndStudentId(noteId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Anotação de treino não encontrada para este aluno."));

        note.setSessionDate(request.sessionDate());
        note.setCategory(request.category());
        note.setTitle(requireTrimmed(request.title(), "Informe um título para a anotação."));
        note.setNotes(requireTrimmed(request.notes(), "Descreva os detalhes do treino ou observação."));

        StudentTrainingNote saved = trainingNoteRepository.save(note);
        return TrainingNoteResponse.from(saved);
    }

    @Transactional
    public void delete(UUID studentId, UUID noteId) {
        StudentTrainingNote note = trainingNoteRepository.findByIdAndStudentId(noteId, studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Anotação de treino não encontrada para este aluno."));
        trainingNoteRepository.delete(note);
    }

    private void ensureStudentExists(UUID studentId) {
        if (!studentRepository.existsById(studentId)) {
            throw new ResourceNotFoundException("Aluno não encontrado.");
        }
    }

    private static String requireTrimmed(String raw, String message) {
        String trimmed = NormalizationUtils.trimToNull(raw);
        if (trimmed == null) {
            throw new IllegalArgumentException(message);
        }
        return trimmed;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
