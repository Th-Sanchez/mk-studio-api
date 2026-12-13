package com.mkstudio.student;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.audit.AuditActor;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.student.dto.TrainingNoteRequest;
import com.mkstudio.student.dto.TrainingNoteResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudentTrainingNoteServiceTest {

    @Mock
    private StudentRepository studentRepository;

    @Mock
    private StudentTrainingNoteRepository trainingNoteRepository;

    private StudentTrainingNoteService service;

    @BeforeEach
    void setUp() {
        service = new StudentTrainingNoteService(studentRepository, trainingNoteRepository);
    }

    @Test
    void listThrowsNotFoundWhenStudentDoesNotExist() {
        UUID studentId = UUID.randomUUID();
        when(studentRepository.existsById(studentId)).thenReturn(false);

        assertThatThrownBy(() -> service.list(studentId))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void createTrimsFieldsAndPopulatesCreatorMetadata() {
        UUID studentId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Student student = new Student();
        student.setId(studentId);
        when(studentRepository.findById(studentId)).thenReturn(Optional.of(student));
        when(trainingNoteRepository.save(any(StudentTrainingNote.class))).thenAnswer(inv -> {
            StudentTrainingNote saved = inv.getArgument(0);
            if (saved.getId() == null) {
                saved.setId(UUID.randomUUID());
            }
            return saved;
        });

        TrainingNoteRequest request = new TrainingNoteRequest(
                LocalDate.of(2026, 12, 13),
                TrainingNoteCategory.PROGRESSION,
                "  Agachamento livre  ",
                "  Subiu carga para 40kg com ótima postura.  "
        );
        AuditActor actor = new AuditActor(userId, "personal@mkstudio.com", "Personal MK", "127.0.0.1", "JUnit");

        TrainingNoteResponse response = service.create(studentId, request, actor);

        ArgumentCaptor<StudentTrainingNote> captor = ArgumentCaptor.forClass(StudentTrainingNote.class);
        verify(trainingNoteRepository).save(captor.capture());

        StudentTrainingNote persisted = captor.getValue();
        assertThat(persisted.getTitle()).isEqualTo("Agachamento livre");
        assertThat(persisted.getNotes()).isEqualTo("Subiu carga para 40kg com ótima postura.");
        assertThat(persisted.getCategory()).isEqualTo(TrainingNoteCategory.PROGRESSION);
        assertThat(persisted.getCreatedByUserId()).isEqualTo(userId);
        assertThat(persisted.getCreatedByName()).isEqualTo("Personal MK");
        assertThat(response.title()).isEqualTo("Agachamento livre");
    }

    @Test
    void listUpdateAndDeleteManageNotesScopedToStudent() {
        UUID studentId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        Student student = new Student();
        student.setId(studentId);

        StudentTrainingNote existing = new StudentTrainingNote();
        existing.setId(noteId);
        existing.setStudent(student);
        existing.setSessionDate(LocalDate.of(2026, 12, 10));
        existing.setCategory(TrainingNoteCategory.WORKOUT);
        existing.setTitle("Treino A");
        existing.setNotes("Adaptação");

        when(studentRepository.existsById(studentId)).thenReturn(true);
        when(trainingNoteRepository.findAllByStudentIdOrderBySessionDateDescCreatedAtDesc(studentId))
                .thenReturn(List.of(existing));
        when(trainingNoteRepository.findByIdAndStudentId(noteId, studentId))
                .thenReturn(Optional.of(existing));
        when(trainingNoteRepository.save(existing)).thenReturn(existing);

        List<TrainingNoteResponse> listed = service.list(studentId);
        assertThat(listed).hasSize(1);
        assertThat(listed.getFirst().title()).isEqualTo("Treino A");

        TrainingNoteResponse updated = service.update(
                studentId,
                noteId,
                new TrainingNoteRequest(
                        LocalDate.of(2026, 12, 12),
                        TrainingNoteCategory.PAIN_RESTRICTION,
                        "Ajuste no joelho",
                        "Reduzir amplitude no leg press"
                )
        );
        assertThat(updated.category()).isEqualTo(TrainingNoteCategory.PAIN_RESTRICTION);
        assertThat(updated.title()).isEqualTo("Ajuste no joelho");

        service.delete(studentId, noteId);
        verify(trainingNoteRepository).delete(existing);
    }

    @Test
    void updateThrowsNotFoundWhenNoteDoesNotBelongToStudent() {
        UUID studentId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        when(trainingNoteRepository.findByIdAndStudentId(noteId, studentId)).thenReturn(Optional.empty());

        TrainingNoteRequest req = new TrainingNoteRequest(
                LocalDate.of(2026, 12, 13),
                TrainingNoteCategory.GENERAL,
                "Título",
                "Detalhes"
        );

        assertThatThrownBy(() -> service.update(studentId, noteId, req))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
