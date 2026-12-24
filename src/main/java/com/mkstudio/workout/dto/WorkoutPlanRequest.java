package com.mkstudio.workout.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record WorkoutPlanRequest(
        @NotBlank(message = "Informe o rótulo da divisão (ex.: A, B, C).")
        @Size(max = 16, message = "O rótulo da divisão deve ter no máximo 16 caracteres.")
        String divisionLabel,
        @NotBlank(message = "Informe o título do treino.")
        @Size(max = 120, message = "O título do treino deve ter no máximo 120 caracteres.")
        String title,
        @Size(max = 2000, message = "As observações da divisão devem ter no máximo 2000 caracteres.")
        String goalNotes,
        Boolean active,
        Integer displayOrder,
        @NotEmpty(message = "Adicione pelo menos um exercício à divisão.")
        @Valid
        List<WorkoutExerciseRequest> exercises
) {
}
