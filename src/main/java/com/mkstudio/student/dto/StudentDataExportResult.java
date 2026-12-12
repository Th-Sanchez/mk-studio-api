package com.mkstudio.student.dto;

public record StudentDataExportResult(
        StudentDataExportResponse payload,
        String filename
) {
}
