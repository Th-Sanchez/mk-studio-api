package com.mkstudio.student.dto;

import com.mkstudio.student.TrainingNoteCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record TrainingNoteRequest(
        @NotNull(message = "Informe a data da sessão ou observação.")
        LocalDate sessionDate,
        @NotNull(message = "Selecione uma categoria para a anotação.")
        TrainingNoteCategory category,
        @NotBlank(message = "Informe um título para a anotação.")
        @Size(max = 120, message = "O título pode ter no máximo 120 caracteres.")
        String title,
        @NotBlank(message = "Descreva os detalhes do treino ou observação.")
        @Size(max = 4000, message = "A anotação pode ter no máximo 4000 caracteres.")
        String notes
) {
}
