package com.mkstudio.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.mkstudio.observability.ErrorReporter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    @Test
    void reportsUnexpectedErrorsToErrorReporterButSkipsClientValidationErrors() {
        List<Throwable> capturedExceptions = new ArrayList<>();
        List<Map<String, String>> capturedTags = new ArrayList<>();
        ErrorReporter recordingReporter = (throwable, tags) -> {
            capturedExceptions.add(throwable);
            capturedTags.add(tags);
        };
        GlobalExceptionHandler handlerWithReporter = new GlobalExceptionHandler(recordingReporter);

        handlerWithReporter.handleIllegalArgument(new IllegalArgumentException("campo invalido"));
        assertThat(capturedExceptions).isEmpty();

        IllegalStateException unexpected = new IllegalStateException("falha-inesperada");
        ResponseEntity<ApiError> response = handlerWithReporter.handleGeneric(unexpected);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(capturedExceptions).containsExactly(unexpected);
        assertThat(capturedTags).containsExactly(Map.of("http_status", "500"));
    }
}
