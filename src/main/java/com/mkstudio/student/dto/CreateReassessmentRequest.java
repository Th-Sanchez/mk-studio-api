package com.mkstudio.student.dto;

import com.mkstudio.student.PrimaryGoal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CreateReassessmentRequest(
        @DecimalMin(value = "20.0", message = "Peso inválido.")
        @DecimalMax(value = "350.0", message = "Peso inválido.")
        BigDecimal weightKg,

        @DecimalMin(value = "100.0", message = "Altura inválida (informe em cm).")
        @DecimalMax(value = "250.0", message = "Altura inválida (informe em cm).")
        BigDecimal heightCm,

        @DecimalMin(value = "1.0", message = "Percentual de gordura inválido.")
        @DecimalMax(value = "75.0", message = "Percentual de gordura inválido.")
        BigDecimal bodyFatPercentage,

        @DecimalMin(value = "10.0", message = "Massa muscular inválida.")
        @DecimalMax(value = "150.0", message = "Massa muscular inválida.")
        BigDecimal muscleMassKg,

        @Size(max = 20, message = "Pressão arterial inválida.")
        String bloodPressure,

        @Min(value = 30, message = "Frequência cardíaca inválida.")
        @Max(value = 220, message = "Frequência cardíaca inválida.")
        Integer restingHeartRate,

        @Size(max = 5000, message = "As observações do profissional devem ter no máximo 5000 caracteres.")
        String professionalNotes,

        PrimaryGoal primaryGoal,

        @Size(max = 150, message = "A descrição do objetivo deve ter no máximo 150 caracteres.")
        String primaryGoalOther,

        @Size(max = 150, message = "O objetivo secundário deve ter no máximo 150 caracteres.")
        String secondaryGoal,

        @Size(max = 150, message = "A região corporal em foco deve ter no máximo 150 caracteres.")
        String focusBodyArea,

        @Size(max = 255, message = "A disponibilidade semanal deve ter no máximo 255 caracteres.")
        String weeklyAvailability,

        @Min(value = 1, message = "A frequência semanal pretendida deve ser entre 1 e 7.")
        @Max(value = 7, message = "A frequência semanal pretendida deve ser entre 1 e 7.")
        Integer intendedWeeklyFrequency,

        @Valid
        BodyPerimetryDto perimetry
) {
    public CreateReassessmentRequest(
            BigDecimal weightKg,
            BigDecimal heightCm,
            BigDecimal bodyFatPercentage,
            BigDecimal muscleMassKg,
            String bloodPressure,
            Integer restingHeartRate,
            String professionalNotes,
            PrimaryGoal primaryGoal,
            String primaryGoalOther,
            String secondaryGoal,
            String focusBodyArea,
            String weeklyAvailability,
            Integer intendedWeeklyFrequency
    ) {
        this(
                weightKg,
                heightCm,
                bodyFatPercentage,
                muscleMassKg,
                bloodPressure,
                restingHeartRate,
                professionalNotes,
                primaryGoal,
                primaryGoalOther,
                secondaryGoal,
                focusBodyArea,
                weeklyAvailability,
                intendedWeeklyFrequency,
                null
        );
    }
}
