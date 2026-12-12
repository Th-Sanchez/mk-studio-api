package com.mkstudio.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ResponseEntity;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void logsUnexpectedExceptionWithStackTraceAndKeepsGenericMessage(CapturedOutput output) {
        ResponseEntity<ApiError> response = handler.handleGeneric(new IllegalStateException("boom-interno"));

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Erro interno inesperado. Tente novamente em instantes.");
        assertThat(output).contains("IllegalStateException").contains("boom-interno");
    }
}
