package com.mkstudio.student.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;

public record BodyPerimetryDto(
        @DecimalMin(value = "10.0", message = "Medida de tórax inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de tórax inválida (cm).")
        BigDecimal chestCm,

        @DecimalMin(value = "10.0", message = "Medida de cintura inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de cintura inválida (cm).")
        BigDecimal waistCm,

        @DecimalMin(value = "10.0", message = "Medida de abdômen inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de abdômen inválida (cm).")
        BigDecimal abdomenCm,

        @DecimalMin(value = "10.0", message = "Medida de quadril inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de quadril inválida (cm).")
        BigDecimal hipCm,

        @DecimalMin(value = "10.0", message = "Medida de braço direito inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de braço direito inválida (cm).")
        BigDecimal rightArmCm,

        @DecimalMin(value = "10.0", message = "Medida de braço esquerdo inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de braço esquerdo inválida (cm).")
        BigDecimal leftArmCm,

        @DecimalMin(value = "10.0", message = "Medida de coxa direita inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de coxa direita inválida (cm).")
        BigDecimal rightThighCm,

        @DecimalMin(value = "10.0", message = "Medida de coxa esquerda inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de coxa esquerda inválida (cm).")
        BigDecimal leftThighCm,

        @DecimalMin(value = "10.0", message = "Medida de panturrilha inválida (cm).")
        @DecimalMax(value = "250.0", message = "Medida de panturrilha inválida (cm).")
        BigDecimal calfCm
) {
    public boolean hasAnyValue() {
        return chestCm != null
                || waistCm != null
                || abdomenCm != null
                || hipCm != null
                || rightArmCm != null
                || leftArmCm != null
                || rightThighCm != null
                || leftThighCm != null
                || calfCm != null;
    }
}
