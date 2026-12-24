package com.mkstudio.report;

import com.mkstudio.report.dto.ManagerialReportResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private final ManagerialReportService reportService;
    private final ManagerialReportExportService exportService;

    public AdminReportController(
            ManagerialReportService reportService,
            ManagerialReportExportService exportService
    ) {
        this.reportService = reportService;
        this.exportService = exportService;
    }

    @GetMapping("/overview")
    public ManagerialReportResponse overview(
            @RequestParam(required = false) Integer months,
            @RequestParam(required = false) String fromMonth,
            @RequestParam(required = false) String toMonth
    ) {
        return reportService.buildReport(months, fromMonth, toMonth);
    }

    @GetMapping("/export.csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) Integer months,
            @RequestParam(required = false) String fromMonth,
            @RequestParam(required = false) String toMonth
    ) {
        ManagerialReportResponse report = reportService.buildReport(months, fromMonth, toMonth);
        byte[] csv = exportService.toCsv(report);
        String filename = "relatorio-gerencial-" + report.fromMonth() + "-a-" + report.toMonth() + ".csv";

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(csv);
    }

    @GetMapping("/export.pdf")
    public ResponseEntity<byte[]> exportPdf(
            @RequestParam(required = false) Integer months,
            @RequestParam(required = false) String fromMonth,
            @RequestParam(required = false) String toMonth
    ) {
        ManagerialReportResponse report = reportService.buildReport(months, fromMonth, toMonth);
        byte[] pdf = exportService.toPdf(report);
        String filename = "relatorio-gerencial-" + report.fromMonth() + "-a-" + report.toMonth() + ".pdf";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(pdf);
    }
}
