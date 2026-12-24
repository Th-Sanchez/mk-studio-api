package com.mkstudio.portal.dto;

import java.util.List;

public record StudentEvolutionResponse(
        List<StudentEvolutionItemResponse> assessments
) {
}
