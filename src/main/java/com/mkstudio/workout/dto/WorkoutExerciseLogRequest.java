package com.mkstudio.workout.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record WorkoutExerciseLogRequest(
        @NotNull(message = "Informe a data de execução.")
        LocalDate performedDate,
        @Min(value = 1, message = "O número de séries realizadas deve ser entre 1 e 30.")
        @Max(value = 30, message = "O número de séries realizadas deve ser entre 1 e 30.")
        Integer setsCompleted,
        @Size(max = 30, message = "As repetições realizadas devem ter no máximo 30 caracteres.")
        String repsPerformed,
        @NotNull(message = "Informe a carga utilizada (kg).")
        @DecimalMin(value = "0.0", message = "A carga utilizada não pode ser negativa.")
        BigDecimal loadKg,
        @Size(max = 1000, message = "As observações devem ter no máximo 1000 caracteres.")
        String notes
) {
}
