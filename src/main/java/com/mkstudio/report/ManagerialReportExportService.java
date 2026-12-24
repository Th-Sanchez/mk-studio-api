package com.mkstudio.report;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.mkstudio.report.dto.ManagerialReportResponse;
import com.mkstudio.report.dto.ManagerialReportSummaryResponse;
import com.mkstudio.report.dto.MonthlyMetricPointResponse;
import com.mkstudio.report.dto.OccupancyCellResponse;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class ManagerialReportExportService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATETIME_BR =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final Color COLOR_BLACK = new Color(17, 17, 17);
    private static final Color COLOR_STONE = new Color(102, 98, 92);
    private static final Color COLOR_GOLD = new Color(197, 155, 39);
    private static final Color COLOR_GOLD_DARK = new Color(146, 109, 14);
    private static final Color COLOR_ALABASTER = new Color(250, 247, 240);
    private static final Color COLOR_HAIRLINE = new Color(229, 224, 213);

    private static final Font FONT_BRAND = new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 17, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_SECTION = new Font(Font.HELVETICA, 10, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_LABEL = new Font(Font.HELVETICA, 7.5f, Font.BOLD, COLOR_STONE);
    private static final Font FONT_BODY = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, COLOR_BLACK);
    private static final Font FONT_KPI = new Font(Font.HELVETICA, 13, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_MUTED = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_STONE);

    public byte[] toCsv(ManagerialReportResponse report) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');

        ManagerialReportSummaryResponse s = report.summary();
        sb.append("MK STUDIO — RELATORIO GERENCIAL\n");
        sb.append("Periodo;").append(report.fromMonth()).append(" a ").append(report.toMonth()).append('\n');
        sb.append("Gerado em;").append(DATETIME_BR.format(report.generatedAt().atZone(SAO_PAULO))).append("\n\n");

        sb.append("RESUMO DO PERIODO\n");
        sb.append("Indicador;Valor\n");
        sb.append("Receita prevista (R$);").append(formatCsvMoney(s.totalExpectedCents())).append('\n');
        sb.append("Receita recebida (R$);").append(formatCsvMoney(s.totalReceivedCents())).append('\n');
        sb.append("Em atraso (R$);").append(formatCsvMoney(s.totalOverdueCents())).append('\n');
        sb.append("Taxa de recebimento (%);").append(formatDecimal(s.collectionRatePercent())).append('\n');
        sb.append("Taxa de inadimplencia (%);").append(formatDecimal(s.delinquencyRatePercent())).append('\n');
        sb.append("Alunos ativos atuais;").append(s.activeStudentsNow()).append('\n');
        sb.append("Novos alunos no periodo;").append(s.newStudentsInPeriod()).append('\n');
        sb.append("Inativados (churn) no periodo;").append(s.churnedStudentsInPeriod()).append('\n');
        sb.append("Retencao media (%);").append(formatDecimal(s.averageRetentionRatePercent())).append('\n');
        sb.append("Sessoes no periodo;").append(s.totalSessionsInPeriod()).append('\n');
        sb.append("Sessoes concluidas;").append(s.completedSessionsInPeriod()).append('\n');
        sb.append("Taxa de frequencia (%);").append(formatDecimal(s.attendanceRatePercent())).append('\n');
        sb.append("Horario de pico;").append(s.peakDayLabel() != null ? s.peakDayLabel() + " " + s.peakHourSlot() : "-").append("\n\n");

        sb.append("EVOLUCAO MENSAL\n");
        sb.append("Mes;Previsto (R$);Recebido (R$);Em atraso (R$);Inadimplencia (%);Novos;Churn;Base ativa;Retencao (%);Concluidas;Faltas\n");
        for (MonthlyMetricPointResponse m : report.monthlySeries()) {
            sb.append(m.month()).append(';')
                    .append(formatCsvMoney(m.expectedCents())).append(';')
                    .append(formatCsvMoney(m.receivedCents())).append(';')
                    .append(formatCsvMoney(m.overdueCents())).append(';')
                    .append(formatDecimal(m.delinquencyRatePercent())).append(';')
                    .append(m.newStudentsCount()).append(';')
                    .append(m.churnedStudentsCount()).append(';')
                    .append(m.activeBaseEstimate()).append(';')
                    .append(formatDecimal(m.retentionRatePercent())).append(';')
                    .append(m.completedSessionsCount()).append(';')
                    .append(m.missedSessionsCount()).append('\n');
        }

        sb.append("\nOCUPACAO DA AGENDA\n");
        sb.append("Dia;Horario;Sessoes;Concluidas;Intensidade (%)\n");
        for (OccupancyCellResponse cell : report.occupancyHeatmap()) {
            if (cell.sessionCount() > 0) {
                sb.append(cell.dayLabel()).append(';')
                        .append(String.format("%02d:00-%02d:00", cell.hour(), cell.hour() + 1)).append(';')
                        .append(cell.sessionCount()).append(';')
                        .append(cell.completedCount()).append(';')
                        .append(cell.intensityPercent()).append('\n');
            }
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] toPdf(ManagerialReportResponse report) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 32, 32, 36, 36);
            PdfWriter.getInstance(document, baos);
            document.open();

            Paragraph brand = new Paragraph("MK STUDIO PERSONAL TRAINING", FONT_BRAND);
            brand.setSpacingAfter(2);
            document.add(brand);

            Paragraph title = new Paragraph("Relatório Gerencial", FONT_TITLE);
            title.setSpacingAfter(4);
            document.add(title);

            Paragraph meta = new Paragraph(
                    "Período: " + report.fromMonth() + " a " + report.toMonth()
                            + " (" + report.monthsCount() + " mês(es))  ·  Gerado em "
                            + DATETIME_BR.format(report.generatedAt().atZone(SAO_PAULO)),
                    FONT_MUTED
            );
            meta.setSpacingAfter(12);
            document.add(meta);

            // Divider line
            PdfPTable divider = new PdfPTable(1);
            divider.setWidthPercentage(100);
            divider.setSpacingAfter(14);
            PdfPCell lineCell = new PdfPCell(new Phrase(""));
            lineCell.setFixedHeight(2f);
            lineCell.setBackgroundColor(COLOR_GOLD);
            lineCell.setBorder(Rectangle.NO_BORDER);
            divider.addCell(lineCell);
            document.add(divider);

            // KPIs
            document.add(sectionTitle("KPIs Consolidados"));
            ManagerialReportSummaryResponse s = report.summary();
            PdfPTable kpiTable = new PdfPTable(4);
            kpiTable.setWidthPercentage(100);
            kpiTable.setSpacingBefore(6);
            kpiTable.setSpacingAfter(14);
            kpiTable.addCell(kpiCell("RECEBIDO / PREVISTO", formatBrl(s.totalReceivedCents()),
                    formatBrl(s.totalExpectedCents()) + " · " + formatDecimal(s.collectionRatePercent()) + "%"));
            kpiTable.addCell(kpiCell("INADIMPLÊNCIA", formatDecimal(s.delinquencyRatePercent()) + "%",
                    formatBrl(s.totalOverdueCents()) + " em atraso"));
            kpiTable.addCell(kpiCell("RETENÇÃO MÉDIA", formatDecimal(s.averageRetentionRatePercent()) + "%",
                    s.activeStudentsNow() + " ativos · +" + s.newStudentsInPeriod() + " / -" + s.churnedStudentsInPeriod()));
            kpiTable.addCell(kpiCell("FREQUÊNCIA", formatDecimal(s.attendanceRatePercent()) + "%",
                    s.completedSessionsInPeriod() + " concluídas"
                            + (s.peakDayLabel() != null ? " · " + s.peakDayLabel() + " " + s.peakHourSlot() : "")));
            document.add(kpiTable);

            // Evolução mensal
            document.add(sectionTitle("Evolução Mensal"));
            PdfPTable table = new PdfPTable(new float[]{1.2f, 1.5f, 1.5f, 1.2f, 0.8f, 0.8f, 1.1f, 1.0f});
            table.setWidthPercentage(100);
            table.setSpacingBefore(6);
            table.setSpacingAfter(14);

            for (String header : new String[]{
                    "Mês", "Previsto", "Recebido", "Inadimpl.", "Novos", "Churn", "Retenção", "Concluídas"
            }) {
                table.addCell(headerCell(header));
            }
            for (MonthlyMetricPointResponse m : report.monthlySeries()) {
                table.addCell(bodyCell(m.month(), Element.ALIGN_LEFT));
                table.addCell(bodyCell(formatBrl(m.expectedCents()), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(formatBrl(m.receivedCents()), Element.ALIGN_RIGHT));
                table.addCell(bodyCell(formatDecimal(m.delinquencyRatePercent()) + "%", Element.ALIGN_RIGHT));
                table.addCell(bodyCell(String.valueOf(m.newStudentsCount()), Element.ALIGN_CENTER));
                table.addCell(bodyCell(String.valueOf(m.churnedStudentsCount()), Element.ALIGN_CENTER));
                table.addCell(bodyCell(formatDecimal(m.retentionRatePercent()) + "%", Element.ALIGN_RIGHT));
                table.addCell(bodyCell(String.valueOf(m.completedSessionsCount()), Element.ALIGN_CENTER));
            }
            document.add(table);

            // Top occupancy slots
            List<OccupancyCellResponse> topSlots = report.occupancyHeatmap().stream()
                    .filter(c -> c.sessionCount() > 0)
                    .sorted(Comparator.comparingInt(OccupancyCellResponse::sessionCount).reversed())
                    .limit(15)
                    .toList();

            document.add(sectionTitle("Horários de Maior Ocupação (Top 15)"));
            if (topSlots.isEmpty()) {
                Paragraph empty = new Paragraph("Nenhuma sessão registrada no período selecionado.", FONT_MUTED);
                empty.setSpacingBefore(4);
                document.add(empty);
            } else {
                PdfPTable occTable = new PdfPTable(new float[]{1.5f, 2f, 1.2f, 1.2f, 1.2f});
                occTable.setWidthPercentage(100);
                occTable.setSpacingBefore(6);
                for (String header : new String[]{"Dia", "Faixa horária", "Sessões", "Concluídas", "Ocupação"}) {
                    occTable.addCell(headerCell(header));
                }
                for (OccupancyCellResponse c : topSlots) {
                    occTable.addCell(bodyCell(c.dayLabel(), Element.ALIGN_LEFT));
                    occTable.addCell(bodyCell(String.format("%02d:00–%02d:00", c.hour(), c.hour() + 1), Element.ALIGN_LEFT));
                    occTable.addCell(bodyCell(String.valueOf(c.sessionCount()), Element.ALIGN_CENTER));
                    occTable.addCell(bodyCell(String.valueOf(c.completedCount()), Element.ALIGN_CENTER));
                    occTable.addCell(bodyCell(c.intensityPercent() + "%", Element.ALIGN_RIGHT));
                }
                document.add(occTable);
            }

            document.close();
            return baos.toByteArray();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar PDF gerencial.", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Erro ao exportar relatório em PDF.", ex);
        }
    }

    private static Paragraph sectionTitle(String text) {
        Paragraph p = new Paragraph(text.toUpperCase(PT_BR), FONT_SECTION);
        p.setSpacingBefore(4);
        p.setSpacingAfter(2);
        return p;
    }

    private static PdfPCell kpiCell(String label, String value, String detail) {
        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(COLOR_ALABASTER);
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setBorderWidth(0.75f);
        cell.setPadding(8f);
        Paragraph pLabel = new Paragraph(label, FONT_LABEL);
        pLabel.setSpacingAfter(3);
        Paragraph pVal = new Paragraph(value, FONT_KPI);
        pVal.setSpacingAfter(2);
        Paragraph pDet = new Paragraph(detail, FONT_MUTED);
        cell.addElement(pLabel);
        cell.addElement(pVal);
        cell.addElement(pDet);
        return cell;
    }

    private static PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, FONT_LABEL));
        cell.setBackgroundColor(COLOR_ALABASTER);
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setBorderWidth(0.5f);
        cell.setPadding(5f);
        cell.setHorizontalAlignment(Element.ALIGN_LEFT);
        return cell;
    }

    private static PdfPCell bodyCell(String text, int alignment) {
        PdfPCell cell = new PdfPCell(new Phrase(text, FONT_BODY));
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setBorderWidth(0.5f);
        cell.setPadding(4.5f);
        cell.setHorizontalAlignment(alignment);
        return cell;
    }

    private static String formatBrl(long cents) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(PT_BR);
        return nf.format(cents / 100.0);
    }

    private static String formatCsvMoney(long cents) {
        return String.format(PT_BR, "%.2f", cents / 100.0);
    }

    private static String formatDecimal(double value) {
        return String.format(PT_BR, "%.1f", value);
    }
}
