package com.mkstudio.report.dto;

import java.time.Instant;
import java.util.List;

public record ManagerialReportResponse(
        String fromMonth,
        String toMonth,
        int monthsCount,
        Instant generatedAt,
        ManagerialReportSummaryResponse summary,
        List<MonthlyMetricPointResponse> monthlySeries,
        int maxCellSessions,
        List<OccupancyCellResponse> occupancyHeatmap
) {
}
