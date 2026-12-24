package com.mkstudio.workout.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

public record WorkoutExerciseRequest(
        UUID id,
        @NotBlank(message = "Informe o nome do exercício.")
        @Size(max = 120, message = "O nome do exercício deve ter no máximo 120 caracteres.")
        String name,
        @Size(max = 60, message = "O grupo muscular deve ter no máximo 60 caracteres.")
        String muscleGroup,
        @NotNull(message = "Informe a quantidade de séries.")
        @Min(value = 1, message = "O número de séries deve ser entre 1 e 30.")
        @Max(value = 30, message = "O número de séries deve ser entre 1 e 30.")
        Integer setsCount,
        @NotBlank(message = "Informe a faixa de repetições.")
        @Size(max = 30, message = "As repetições devem ter no máximo 30 caracteres.")
        String repsTarget,
        @DecimalMin(value = "0.0", message = "A carga sugerida não pode ser negativa.")
        BigDecimal targetLoadKg,
        @Min(value = 0, message = "O descanso deve ser entre 0 e 600 segundos.")
        @Max(value = 600, message = "O descanso deve ser entre 0 e 600 segundos.")
        Integer restSeconds,
        @Size(max = 1000, message = "As observações do exercício devem ter no máximo 1000 caracteres.")
        String notes
) {
}
