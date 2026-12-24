package com.mkstudio.payout;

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
import com.mkstudio.payout.dto.InstructorPayoutSummaryResponse;
import com.mkstudio.payout.dto.PayoutClosingResponse;
import com.mkstudio.payout.dto.PayoutSessionItemResponse;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class InstructorPayoutExportService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter DATE_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATETIME_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private static final Color COLOR_BLACK = new Color(17, 17, 17);
    private static final Color COLOR_STONE = new Color(102, 98, 92);
    private static final Color COLOR_GOLD = new Color(197, 155, 39);
    private static final Color COLOR_GOLD_DARK = new Color(146, 109, 14);
    private static final Color COLOR_ALABASTER = new Color(250, 247, 240);
    private static final Color COLOR_HAIRLINE = new Color(229, 224, 213);

    private static final Font FONT_BRAND = new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_SECTION = new Font(Font.HELVETICA, 9.5f, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_LABEL = new Font(Font.HELVETICA, 7.5f, Font.BOLD, COLOR_STONE);
    private static final Font FONT_BODY = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, COLOR_BLACK);
    private static final Font FONT_KPI = new Font(Font.HELVETICA, 13, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_MUTED = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_STONE);

    public byte[] toCsv(String referenceMonth, InstructorPayoutSummaryResponse statement) {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("MK STUDIO — DEMONSTRATIVO DE REPASSE\n");
        sb.append("Profissional;").append(statement.instructorName()).append('\n');
        sb.append("E-mail;").append(statement.instructorEmail()).append('\n');
        sb.append("Mes de referencia;").append(referenceMonth).append('\n');
        sb.append("Regra de remuneracao;").append(describeRule(statement)).append('\n');
        sb.append("Sessoes concluidas elegiveis;").append(statement.completedSessionsCount()).append('\n');
        sb.append("Sessoes ignoradas (canceladas/faltas);").append(statement.ignoredSessionsCount()).append('\n');
        sb.append("Receita base (R$);").append(formatCsvMoney(statement.baseRevenueCents())).append('\n');
        sb.append("Total a pagar (R$);").append(formatCsvMoney(statement.totalPayoutCents())).append('\n');

        PayoutClosingResponse closing = statement.closing();
        if (closing != null) {
            sb.append("Status fechamento;").append(closing.status().name()).append('\n');
            sb.append("Fechado por;").append(closing.closedByName() != null ? closing.closedByName() : "-")
                    .append(" em ").append(DATETIME_BR.format(closing.closedAt().atZone(SAO_PAULO))).append('\n');
            if (closing.paidAt() != null) {
                sb.append("Pago por;").append(closing.paidByName() != null ? closing.paidByName() : "-")
                        .append(" em ").append(DATETIME_BR.format(closing.paidAt().atZone(SAO_PAULO))).append('\n');
            }
        } else {
            sb.append("Status fechamento;ABERTO (PREVIA)\n");
        }

        sb.append("\nSESSOES ELEGIVEIS (COMPLETED)\n");
        sb.append("Data;Horario;Aluno;Receita atribuida (R$);Repasse (R$)\n");
        for (PayoutSessionItemResponse item : statement.sessions()) {
            sb.append(DATE_BR.format(item.sessionDate())).append(';')
                    .append(item.startTime().toString(), 0, 5).append('-').append(item.endTime().toString(), 0, 5).append(';')
                    .append(item.studentFullName()).append(';')
                    .append(formatCsvMoney(item.attributedRevenueCents())).append(';')
                    .append(formatCsvMoney(item.payoutCents())).append('\n');
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] toPdf(String referenceMonth, InstructorPayoutSummaryResponse statement) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 32, 32, 36, 36);
            PdfWriter.getInstance(document, baos);
            document.open();

            Paragraph brand = new Paragraph("MK STUDIO PERSONAL TRAINING", FONT_BRAND);
            brand.setSpacingAfter(2);
            document.add(brand);

            Paragraph title = new Paragraph("Demonstrativo Mensal de Repasse", FONT_TITLE);
            title.setSpacingAfter(4);
            document.add(title);

            Paragraph subtitle = new Paragraph(
                    statement.instructorName() + " (" + statement.instructorEmail() + ")  ·  Referência: "
                            + referenceMonth + "  ·  " + describeRule(statement),
                    FONT_MUTED
            );
            subtitle.setSpacingAfter(10);
            document.add(subtitle);

            PdfPTable divider = new PdfPTable(1);
            divider.setWidthPercentage(100);
            divider.setSpacingAfter(12);
            PdfPCell line = new PdfPCell(new Phrase(""));
            line.setFixedHeight(2f);
            line.setBackgroundColor(COLOR_GOLD);
            line.setBorder(Rectangle.NO_BORDER);
            divider.addCell(line);
            document.add(divider);

            PdfPTable kpiTable = new PdfPTable(3);
            kpiTable.setWidthPercentage(100);
            kpiTable.setSpacingAfter(12);
            kpiTable.addCell(kpiCell("TOTAL A PAGAR", formatBrl(statement.totalPayoutCents()),
                    statement.closing() != null ? "Status: " + statement.closing().status().name() : "Prévia aberta"));
            kpiTable.addCell(kpiCell("SESSÕES ELEGÍVEIS", String.valueOf(statement.completedSessionsCount()),
                    statement.ignoredSessionsCount() + " ignoradas (cancel./falta)"));
            kpiTable.addCell(kpiCell("RECEITA BASE", formatBrl(statement.baseRevenueCents()),
                    describeRule(statement)));
            document.add(kpiTable);

            PayoutClosingResponse closing = statement.closing();
            if (closing != null) {
                Paragraph audit = new Paragraph(
                        "Auditoria: fechado por " + (closing.closedByName() != null ? closing.closedByName() : "-")
                                + " em " + DATETIME_BR.format(closing.closedAt().atZone(SAO_PAULO))
                                + (closing.paidAt() != null
                                ? "  ·  pago em " + DATETIME_BR.format(closing.paidAt().atZone(SAO_PAULO))
                                : ""),
                        FONT_MUTED
                );
                audit.setSpacingAfter(12);
                document.add(audit);
            }

            Paragraph sec = new Paragraph("SESSÕES CONCLUÍDAS (COMPLETED)", FONT_SECTION);
            sec.setSpacingAfter(6);
            document.add(sec);

            if (statement.sessions().isEmpty()) {
                document.add(new Paragraph("Nenhuma sessão concluída elegível neste mês.", FONT_MUTED));
            } else {
                PdfPTable table = new PdfPTable(new float[]{1.2f, 1.3f, 3.0f, 1.4f, 1.4f});
                table.setWidthPercentage(100);
                for (String header : new String[]{"Data", "Horário", "Aluno", "Base atrib.", "Repasse"}) {
                    table.addCell(headerCell(header));
                }
                for (PayoutSessionItemResponse item : statement.sessions()) {
                    table.addCell(bodyCell(DATE_BR.format(item.sessionDate()), Element.ALIGN_LEFT));
                    table.addCell(bodyCell(
                            item.startTime().toString().substring(0, 5) + "–" + item.endTime().toString().substring(0, 5),
                            Element.ALIGN_CENTER
                    ));
                    table.addCell(bodyCell(item.studentFullName(), Element.ALIGN_LEFT));
                    table.addCell(bodyCell(formatBrl(item.attributedRevenueCents()), Element.ALIGN_RIGHT));
                    table.addCell(bodyCell(formatBrl(item.payoutCents()), Element.ALIGN_RIGHT));
                }
                document.add(table);
            }

            document.close();
            return baos.toByteArray();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar PDF de repasse.", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Erro ao exportar demonstrativo de repasse em PDF.", ex);
        }
    }

    private static String describeRule(InstructorPayoutSummaryResponse s) {
        return switch (s.payoutModel()) {
            case FIXED_PER_SESSION -> "Fixo " + formatBrl(s.payoutFixedCents() != null ? s.payoutFixedCents() : 0) + " / sessão";
            case PERCENTAGE -> "Comissão " + (s.payoutPercentage() != null ? s.payoutPercentage().toPlainString().replace('.', ',') : "0") + "%";
            case NONE -> "Sem regra de repasse";
        };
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
        cell.addElement(pLabel);
        cell.addElement(pVal);
        cell.addElement(new Paragraph(detail, FONT_MUTED));
        return cell;
    }

    private static PdfPCell headerCell(String text) {
        PdfPCell cell = new PdfPCell(new Phrase(text, FONT_LABEL));
        cell.setBackgroundColor(COLOR_ALABASTER);
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setBorderWidth(0.5f);
        cell.setPadding(5f);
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
        return NumberFormat.getCurrencyInstance(PT_BR).format(cents / 100.0);
    }

    private static String formatCsvMoney(long cents) {
        return String.format(PT_BR, "%.2f", cents / 100.0);
    }
}
