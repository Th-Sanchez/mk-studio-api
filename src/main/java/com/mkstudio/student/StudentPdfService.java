package com.mkstudio.student;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.student.model.MedicalHistory;
import com.mkstudio.student.model.PhysicalActivityHistory;
import com.mkstudio.student.model.YesNoDetail;
import com.mkstudio.terms.TermsConstants;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Gera a ficha completa de anamnese e avaliação física do aluno em PDF (A4)
 * utilizando apenas fontes embutidas padrão (Helvetica) para compatibilidade
 * total em containers Alpine Linux sem pacotes de fontes do sistema.
 */
@Service
public class StudentPdfService {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATE_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATETIME_BR =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private static final Color COLOR_BLACK = new Color(17, 17, 17);
    private static final Color COLOR_STONE = new Color(102, 98, 92);
    private static final Color COLOR_GOLD = new Color(197, 155, 39);
    private static final Color COLOR_GOLD_DARK = new Color(146, 109, 14);
    private static final Color COLOR_ALABASTER = new Color(250, 247, 240);
    private static final Color COLOR_HAIRLINE = new Color(229, 224, 213);
    private static final Color COLOR_ALERT_BG = new Color(255, 251, 235);
    private static final Color COLOR_ALERT_TEXT = new Color(146, 64, 14);
    private static final Color COLOR_YES_BG = new Color(254, 243, 199);

    private static final Font FONT_BRAND = new Font(Font.HELVETICA, 9, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_TITLE = new Font(Font.HELVETICA, 17, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_SECTION = new Font(Font.HELVETICA, 10, Font.BOLD, COLOR_GOLD_DARK);
    private static final Font FONT_LABEL = new Font(Font.HELVETICA, 8, Font.BOLD, COLOR_STONE);
    private static final Font FONT_BODY = new Font(Font.HELVETICA, 9.5f, Font.NORMAL, COLOR_BLACK);
    private static final Font FONT_BODY_BOLD = new Font(Font.HELVETICA, 9.5f, Font.BOLD, COLOR_BLACK);
    private static final Font FONT_MUTED = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, COLOR_STONE);
    private static final Font FONT_LEGAL = new Font(Font.HELVETICA, 8.5f, Font.NORMAL, COLOR_BLACK);
    private static final Font FONT_ALERT_TITLE = new Font(Font.HELVETICA, 9.5f, Font.BOLD, COLOR_ALERT_TEXT);
    private static final Font FONT_FOOTER = new Font(Font.HELVETICA, 8, Font.NORMAL, COLOR_STONE);

    public String buildFilename(Student student) {
        return buildExportFilename(student, "anamnese", "pdf");
    }

    public static String buildExportFilename(Student student, String prefix, String extension) {
        String normalized = Normalizer.normalize(
                        student.getFullName() == null ? "aluno" : student.getFullName(),
                        Normalizer.Form.NFD
                )
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");

        if (normalized.isEmpty()) {
            normalized = "aluno";
        }
        if (normalized.length() > 40) {
            normalized = normalized.substring(0, 40).replaceAll("-+$", "");
        }

        String shortId = student.getId() == null
                ? "ficha"
                : student.getId().toString().replace("-", "").substring(0, 6);
        return prefix + "-" + normalized + "-" + shortId + "." + extension;
    }

    public byte[] generateAnamnesisPdf(Student student, StudentAnamnesis anamnesis) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document document = new Document(PageSize.A4, 36, 36, 36, 48);

        try {
            PdfWriter writer = PdfWriter.getInstance(document, out);
            writer.setPageEvent(new FooterPageEvent());
            document.open();

            addHeader(document, student);
            addHealthAlertsIfAny(document, anamnesis);
            addPersonalAndEmergencySection(document, student);

            if (anamnesis == null) {
                Paragraph empty = new Paragraph(
                        "Nenhuma ficha de anamnese registrada para este aluno até o momento.",
                        FONT_MUTED
                );
                empty.setSpacingBefore(10);
                document.add(empty);
            } else {
                addMedicalHistorySection(document, anamnesis.getMedicalHistory());
                addActivityAndGoalsSection(document, anamnesis);
                addAssessmentSection(document, anamnesis);
                addConsentAndSignatureSection(document, anamnesis);
            }

            document.close();
            return out.toByteArray();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar PDF da ficha do aluno.", ex);
        }
    }

    private void addHeader(Document document, Student student) throws DocumentException {
        PdfPTable bar = new PdfPTable(1);
        bar.setWidthPercentage(100);
        PdfPCell accent = new PdfPCell(new Phrase(""));
        accent.setFixedHeight(3f);
        accent.setBackgroundColor(COLOR_GOLD);
        accent.setBorder(Rectangle.NO_BORDER);
        bar.addCell(accent);
        bar.setSpacingAfter(8);
        document.add(bar);

        PdfPTable headerTable = new PdfPTable(new float[]{2.2f, 1.3f});
        headerTable.setWidthPercentage(100);
        headerTable.setSpacingAfter(12);

        PdfPCell left = new PdfPCell();
        left.setBorder(Rectangle.BOTTOM);
        left.setBorderColor(COLOR_HAIRLINE);
        left.setPaddingBottom(10);
        left.addElement(new Paragraph("MK STUDIO • PIRACAIA — SP", FONT_BRAND));
        Paragraph title = new Paragraph("FICHA DE ANAMNESE E AVALIAÇÃO", FONT_TITLE);
        title.setSpacingBefore(2);
        left.addElement(title);
        headerTable.addCell(left);

        PdfPCell right = new PdfPCell();
        right.setBorder(Rectangle.BOTTOM);
        right.setBorderColor(COLOR_HAIRLINE);
        right.setPaddingBottom(10);
        right.setHorizontalAlignment(Element.ALIGN_RIGHT);
        String shortCode = student.getId() != null
                ? "REG #MK-" + student.getId().toString().substring(0, 6).toUpperCase(Locale.ROOT)
                : "REG #MK";
        Paragraph pCode = new Paragraph(shortCode, FONT_BODY_BOLD);
        pCode.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(pCode);
        Paragraph pStatus = new Paragraph("Status: " + statusLabel(student.getStatus()), FONT_MUTED);
        pStatus.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(pStatus);
        Paragraph pCreated = new Paragraph(
                "Cadastro: " + formatDate(student.getCreatedAt()) + " • Emissão: " + formatDate(Instant.now()),
                FONT_MUTED
        );
        pCreated.setAlignment(Element.ALIGN_RIGHT);
        right.addElement(pCreated);
        headerTable.addCell(right);

        document.add(headerTable);
    }

    private void addHealthAlertsIfAny(Document document, StudentAnamnesis anamnesis) throws DocumentException {
        if (anamnesis == null) {
            return;
        }
        List<String> alerts = HealthAlertExtractor.extractAlerts(anamnesis.getMedicalHistory());
        if (alerts.isEmpty()) {
            return;
        }

        PdfPTable box = new PdfPTable(1);
        box.setWidthPercentage(100);
        box.setSpacingAfter(12);

        PdfPCell cell = new PdfPCell();
        cell.setBackgroundColor(COLOR_ALERT_BG);
        cell.setBorderColor(COLOR_GOLD);
        cell.setBorderWidth(1f);
        cell.setBorderWidthLeft(3.5f);
        cell.setPadding(9);

        Paragraph title = new Paragraph(
                "ALERTAS DE SAÚDE E LESÕES (" + alerts.size() + ")",
                FONT_ALERT_TITLE
        );
        title.setSpacingAfter(4);
        cell.addElement(title);

        for (String alert : alerts) {
            Paragraph line = new Paragraph("• " + alert, FONT_BODY);
            line.setLeading(13);
            cell.addElement(line);
        }

        box.addCell(cell);
        document.add(box);
    }

    private void addPersonalAndEmergencySection(Document document, Student student) throws DocumentException {
        addSectionTitle(document, "1. DADOS PESSOAIS E ENDEREÇO");

        PdfPTable table = createKeyValueGrid(2);
        addGridCell(table, "Nome completo", safe(student.getFullName()));
        addGridCell(
                table,
                "Nascimento / Idade",
                formatLocalDate(student.getBirthDate()) + " (" + student.calculateAge() + " anos)"
        );
        addGridCell(table, "Sexo", genderLabel(student.getGender()));
        addGridCell(table, "WhatsApp", formatPhone(student.getPhone()));
        addGridCell(table, "E-mail", safeOrDash(student.getEmail()));
        addGridCell(table, "CEP", formatZipCode(student.getAddressZipCode()));

        String addressLine = safe(student.getAddressStreet()) + ", " + safe(student.getAddressNumber())
                + (NormalizationUtils.trimToNull(student.getAddressComplement()) != null
                ? " — " + student.getAddressComplement().trim()
                : "");
        String cityLine = safe(student.getAddressNeighborhood()) + " • "
                + safe(student.getAddressCity()) + "/" + safe(student.getAddressState());
        addSpanningGridCell(table, "Endereço residencial", addressLine + "\n" + cityLine, 2);
        document.add(table);

        addSectionTitle(document, "2. CONTATO DE EMERGÊNCIA");
        PdfPTable emergencyTable = createKeyValueGrid(3);
        addGridCell(emergencyTable, "Nome", safe(student.getEmergencyContactName()));
        addGridCell(emergencyTable, "Parentesco", safe(student.getEmergencyContactRelationship()));
        addGridCell(emergencyTable, "Telefone", formatPhone(student.getEmergencyContactPhone()));
        document.add(emergencyTable);
    }

    private void addMedicalHistorySection(Document document, MedicalHistory history) throws DocumentException {
        addSectionTitle(document, "3. HISTÓRICO MÉDICO E SAÚDE");
        if (history == null) {
            document.add(new Paragraph("Histórico médico não informado.", FONT_MUTED));
            return;
        }

        MedicalHistory.CurrentConditions c = history.currentConditions();
        if (c != null) {
            addSubTitle(document, "Condições atuais");
            PdfPTable condTable = createQuestionTable();
            addYesNoRow(condTable, "Doença diagnosticada", c.diagnosedDisease());
            addYesNoRow(condTable, "Problema cardíaco", c.heartProblem());
            addYesNoRow(condTable, "Pressão arterial alta ou baixa", c.bloodPressureIssue());
            addYesNoRow(condTable, "Diabetes", c.diabetes());
            addYesNoRow(condTable, "Problemas respiratórios", c.respiratoryProblem());
            addYesNoRow(condTable, "Problemas articulares", c.jointProblem());
            addYesNoRow(condTable, "Problemas na coluna", c.spineProblem());
            addYesNoRow(condTable, "Dores frequentes", c.frequentPain());
            addYesNoRow(condTable, "Tontura ou desmaios", c.dizzinessOrFainting());
            addYesNoRow(condTable, "Falta de ar durante atividades físicas", c.shortnessOfBreathDuringExercise());
            addYesNoRow(condTable, "Outra condição de saúde", c.otherHealthCondition());
            document.add(condTable);
        }

        MedicalHistory.InjuryHistory inj = history.injuryHistory();
        if (inj != null) {
            addSubTitle(document, "Histórico de lesões");
            PdfPTable injTable = createQuestionTable();
            addYesNoRow(injTable, "Fratura", inj.fracture());
            addYesNoRow(injTable, "Luxação", inj.dislocation());
            addYesNoRow(injTable, "Lesão muscular", inj.muscleInjury());
            addYesNoRow(injTable, "Lesão ligamentar", inj.ligamentInjury());
            addYesNoRow(injTable, "Limitação de movimento", inj.movementLimitation());
            addYesNoRow(injTable, "Dores durante movimentos específicos", inj.painDuringSpecificMovements());
            addYesNoRow(injTable, "Cirurgia ou procedimento médico", inj.surgeryOrMedicalProcedure());
            addYesNoRow(injTable, "Já interrompeu atividades físicas por saúde", inj.stoppedExerciseForHealthReason());
            addYesNoRow(injTable, "Restrição médica para exercícios físicos", inj.medicalRestrictionForExercise());
            document.add(injTable);
        }

        MedicalHistory.MedicationsAndCare med = history.medicationsAndCare();
        if (med != null) {
            addSubTitle(document, "Medicamentos e acompanhamento");
            PdfPTable medTable = createQuestionTable();
            String medsValue = med.usesMedication()
                    ? (NormalizationUtils.trimToNull(med.medicationsList()) != null
                    ? "Sim — " + med.medicationsList().trim()
                    : "Sim")
                    : "Não";
            addAnswerTextRow(medTable, "Utiliza medicamento atualmente", medsValue, med.usesMedication());
            addBooleanRow(medTable, "Acompanhamento médico regular", med.regularMedicalFollowUp());
            addBooleanRow(medTable, "Acompanhamento com fisioterapeuta", med.physiotherapyFollowUp());
            addYesNoRow(medTable, "Recomendação ou restrição médica", med.medicalRecommendationOrRestriction());
            addBooleanRow(medTable, "Possui exames recentes", med.hasRecentHealthExams());
            document.add(medTable);
        }

        MedicalHistory.FamilyHistory fam = history.familyHistory();
        if (fam != null) {
            addSubTitle(document, "Histórico familiar");
            PdfPTable famTable = createQuestionTable();
            addBooleanRow(famTable, "Doenças cardíacas na família", fam.heartDisease());
            addBooleanRow(famTable, "Diabetes na família", fam.diabetes());
            addBooleanRow(famTable, "Hipertensão na família", fam.hypertension());
            addYesNoRow(famTable, "Doenças hereditárias", fam.hereditaryDiseases());
            if (NormalizationUtils.trimToNull(fam.otherRelevantHistory()) != null) {
                addAnswerTextRow(famTable, "Outro histórico familiar", fam.otherRelevantHistory().trim(), false);
            }
            document.add(famTable);
        }

        MedicalHistory.LifestyleHabits life = history.lifestyleHabits();
        if (life != null) {
            addSubTitle(document, "Hábitos de vida");
            PdfPTable lifeTable = createKeyValueGrid(3);
            addGridCell(lifeTable, "Fuma / Já fumou", (life.smokes() ? "Fuma" : "Não fuma")
                    + " • " + (life.usedToSmoke() ? "Já fumou" : "Nunca fumou"));
            addGridCell(lifeTable, "Consumo frequente de álcool", life.frequentAlcoholConsumption() ? "Sim" : "Não");
            addGridCell(lifeTable, "Sono", sleepQualityLabel(life.sleepQuality()) + " ("
                    + formatDecimal(life.sleepHoursPerNight(), "h/noite") + ")");
            addSpanningGridCell(lifeTable, "Nível de estresse", stressLevelLabel(life.stressLevel()), 3);
            document.add(lifeTable);
        }
    }

    private void addActivityAndGoalsSection(Document document, StudentAnamnesis anamnesis) throws DocumentException {
        addSectionTitle(document, "4. ATIVIDADE FÍSICA E 5. OBJETIVOS");

        PhysicalActivityHistory act = anamnesis.getPhysicalActivityHistory();
        if (act != null) {
            PdfPTable actTable = createQuestionTable();
            String weightTrainingVal = act.practicedWeightTraining()
                    ? (NormalizationUtils.trimToNull(act.weightTrainingDuration()) != null
                    ? "Sim (" + act.weightTrainingDuration().trim() + ")"
                    : "Sim")
                    : "Não";
            addAnswerTextRow(actTable, "Já praticou musculação?", weightTrainingVal, false);

            String activeVal = act.currentlyActive()
                    ? "Sim — " + safeOrDash(act.currentActivity()) + " ("
                    + (act.currentWeeklyFrequency() != null ? act.currentWeeklyFrequency() + "x/semana" : "—") + ")"
                    : "Não — tempo sem treinar: " + safeOrDash(act.timeInactive());
            addAnswerTextRow(actTable, "Pratica atividade física atualmente?", activeVal, false);
            addYesNoRow(actTable, "Experiência negativa durante exercícios", act.negativeExperienceDuringExercise());
            document.add(actTable);
        }

        PdfPTable goalsTable = createKeyValueGrid(2);
        String goalText = anamnesis.getPrimaryGoal() == PrimaryGoal.OTHER
                && NormalizationUtils.trimToNull(anamnesis.getPrimaryGoalOther()) != null
                ? anamnesis.getPrimaryGoalOther().trim()
                : primaryGoalLabel(anamnesis.getPrimaryGoal());
        addGridCell(goalsTable, "Objetivo principal", goalText);
        addGridCell(goalsTable, "Objetivo secundário", safeOrDash(anamnesis.getSecondaryGoal()));
        addGridCell(goalsTable, "Região de maior atenção", safeOrDash(anamnesis.getFocusBodyArea()));
        addGridCell(
                goalsTable,
                "Frequência pretendida",
                anamnesis.getIntendedWeeklyFrequency() != null
                        ? anamnesis.getIntendedWeeklyFrequency() + "x por semana"
                        : "—"
        );
        addSpanningGridCell(goalsTable, "Disponibilidade semanal", safeOrDash(anamnesis.getWeeklyAvailability()), 2);
        document.add(goalsTable);
    }

    private void addAssessmentSection(Document document, StudentAnamnesis anamnesis) throws DocumentException {
        addSectionTitle(document, "6. INFORMAÇÕES FÍSICAS E AVALIAÇÃO");

        PdfPTable table = createKeyValueGrid(3);
        addGridCell(table, "Peso", formatDecimal(anamnesis.getWeightKg(), " kg"));
        addGridCell(table, "Altura", formatDecimal(anamnesis.getHeightCm(), " cm"));
        addGridCell(table, "IMC estimado", formatBmi(anamnesis.getWeightKg(), anamnesis.getHeightCm()));
        addGridCell(table, "% Gordura", formatDecimal(anamnesis.getBodyFatPercentage(), " %"));
        addGridCell(table, "Massa muscular", formatDecimal(anamnesis.getMuscleMassKg(), " kg"));
        addGridCell(
                table,
                "Pressão / FC repouso",
                safeOrDash(anamnesis.getBloodPressure()) + " • "
                        + (anamnesis.getRestingHeartRate() != null
                        ? anamnesis.getRestingHeartRate() + " bpm"
                        : "—")
        );
        addSpanningGridCell(
                table,
                "Observações do profissional responsável",
                safeOrDash(anamnesis.getProfessionalNotes()),
                3
        );
        document.add(table);

        boolean hasPerimetry = anamnesis.getChestCm() != null
                || anamnesis.getWaistCm() != null
                || anamnesis.getAbdomenCm() != null
                || anamnesis.getHipCm() != null
                || anamnesis.getRightArmCm() != null
                || anamnesis.getLeftArmCm() != null
                || anamnesis.getRightThighCm() != null
                || anamnesis.getLeftThighCm() != null
                || anamnesis.getCalfCm() != null;
        if (hasPerimetry) {
            addSubTitle(document, "Perimetria corporal (cm)");
            PdfPTable periTable = createKeyValueGrid(3);
            addGridCell(periTable, "Tórax", formatDecimal(anamnesis.getChestCm(), " cm"));
            addGridCell(periTable, "Cintura", formatDecimal(anamnesis.getWaistCm(), " cm"));
            addGridCell(periTable, "Abdômen", formatDecimal(anamnesis.getAbdomenCm(), " cm"));
            addGridCell(periTable, "Quadril", formatDecimal(anamnesis.getHipCm(), " cm"));
            addGridCell(periTable, "Braço D / E", formatDecimal(anamnesis.getRightArmCm(), " cm") + " / " + formatDecimal(anamnesis.getLeftArmCm(), " cm"));
            addGridCell(periTable, "Coxa D / E", formatDecimal(anamnesis.getRightThighCm(), " cm") + " / " + formatDecimal(anamnesis.getLeftThighCm(), " cm"));
            addSpanningGridCell(periTable, "Panturrilha", formatDecimal(anamnesis.getCalfCm(), " cm"), 3);
            document.add(periTable);
        }
    }

    private void addConsentAndSignatureSection(Document document, StudentAnamnesis anamnesis) throws DocumentException {
        addSectionTitle(document, "7. TERMO DE RESPONSABILIDADE, LGPD E ASSINATURA");

        PdfPTable termsBox = new PdfPTable(1);
        termsBox.setWidthPercentage(100);
        termsBox.setSpacingAfter(8);
        PdfPCell termsCell = new PdfPCell();
        termsCell.setBackgroundColor(COLOR_ALABASTER);
        termsCell.setBorderColor(COLOR_HAIRLINE);
        termsCell.setPadding(9);

        Paragraph tTitle = new Paragraph(TermsConstants.TITLE, FONT_BODY_BOLD);
        tTitle.setSpacingAfter(4);
        termsCell.addElement(tTitle);

        for (String paragraph : TermsConstants.PARAGRAPHS) {
            Paragraph p = new Paragraph(paragraph, FONT_LEGAL);
            p.setLeading(12);
            p.setSpacingAfter(3);
            termsCell.addElement(p);
        }

        Paragraph pTermsAcc = new Paragraph(
                (anamnesis.isTermsAccepted() ? "[ACEITO] " : "[PENDENTE] ")
                        + TermsConstants.TERMS_ACCEPTANCE_LABEL,
                FONT_BODY_BOLD
        );
        pTermsAcc.setSpacingBefore(3);
        termsCell.addElement(pTermsAcc);

        Paragraph pLgpdAcc = new Paragraph(
                (anamnesis.isLgpdConsentAccepted() ? "[ACEITO] " : "[PENDENTE] ")
                        + TermsConstants.LGPD_CONSENT_LABEL,
                FONT_BODY_BOLD
        );
        pLgpdAcc.setSpacingBefore(2);
        termsCell.addElement(pLgpdAcc);

        termsBox.addCell(termsCell);
        document.add(termsBox);

        PdfPTable sigBox = new PdfPTable(1);
        sigBox.setWidthPercentage(100);
        sigBox.setSpacingAfter(8);
        PdfPCell sigCell = new PdfPCell();
        sigCell.setBorderColor(COLOR_GOLD);
        sigCell.setBackgroundColor(COLOR_ALABASTER);
        sigCell.setPadding(8);

        Paragraph sigLabel = new Paragraph("ASSINATURA DIGITAL CAPTURADA", FONT_LABEL);
        sigLabel.setSpacingAfter(4);
        sigCell.addElement(sigLabel);

        Image sigImage = decodeDataUrlImage(anamnesis.getSignatureImage());
        if (sigImage != null) {
            sigImage.scaleToFit(220f, 80f);
            sigImage.setAlignment(Element.ALIGN_LEFT);
            sigCell.addElement(sigImage);
        } else {
            sigCell.addElement(new Paragraph("Assinatura digital registrada (imagem indisponível).", FONT_MUTED));
        }

        sigBox.addCell(sigCell);
        document.add(sigBox);

        PdfPTable auditTable = createKeyValueGrid(2);
        addGridCell(auditTable, "Assinante", safeOrDash(anamnesis.getSignerName()));
        addGridCell(auditTable, "Versão do termo", safeOrDash(anamnesis.getTermsVersion()));
        addGridCell(auditTable, "Data/hora do aceite (Brasília)", formatDateTimeBrAndUtc(anamnesis.getSignedAt()));
        addGridCell(auditTable, "IP do assinante", safeOrDash(anamnesis.getSignerIp()));
        addSpanningGridCell(auditTable, "User-Agent do dispositivo", safeOrDash(anamnesis.getSignerUserAgent()), 2);
        document.add(auditTable);
    }

    private static Image decodeDataUrlImage(String dataUrl) {
        String trimmed = NormalizationUtils.trimToNull(dataUrl);
        if (trimmed == null || !trimmed.startsWith("data:image/")) {
            return null;
        }
        int commaIdx = trimmed.indexOf(',');
        if (commaIdx < 0) {
            return null;
        }
        String header = trimmed.substring(0, commaIdx).toLowerCase(Locale.ROOT);
        if (!header.contains(";base64")) {
            return null;
        }
        try {
            String base64Payload = trimmed.substring(commaIdx + 1).replaceAll("\\s+", "");
            byte[] imageBytes = Base64.getDecoder().decode(base64Payload);
            return Image.getInstance(imageBytes);
        } catch (Exception ignored) {
            return null;
        }
    }

    private void addSectionTitle(Document document, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, FONT_SECTION);
        p.setSpacingBefore(10);
        p.setSpacingAfter(5);
        document.add(p);
    }

    private void addSubTitle(Document document, String text) throws DocumentException {
        Paragraph p = new Paragraph(text, FONT_BODY_BOLD);
        p.setSpacingBefore(6);
        p.setSpacingAfter(3);
        document.add(p);
    }

    private PdfPTable createKeyValueGrid(int columns) {
        PdfPTable table = new PdfPTable(columns);
        table.setWidthPercentage(100);
        table.setSpacingAfter(6);
        return table;
    }

    private void addGridCell(PdfPTable table, String label, String value) {
        PdfPCell cell = new PdfPCell();
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setPadding(6);
        cell.addElement(new Paragraph(label.toUpperCase(Locale.ROOT), FONT_LABEL));
        Paragraph pVal = new Paragraph(value, FONT_BODY);
        pVal.setSpacingBefore(2);
        cell.addElement(pVal);
        table.addCell(cell);
    }

    private void addSpanningGridCell(PdfPTable table, String label, String value, int colspan) {
        PdfPCell cell = new PdfPCell();
        cell.setColspan(colspan);
        cell.setBorderColor(COLOR_HAIRLINE);
        cell.setPadding(6);
        cell.addElement(new Paragraph(label.toUpperCase(Locale.ROOT), FONT_LABEL));
        Paragraph pVal = new Paragraph(value, FONT_BODY);
        pVal.setSpacingBefore(2);
        cell.addElement(pVal);
        table.addCell(cell);
    }

    private PdfPTable createQuestionTable() {
        PdfPTable table = new PdfPTable(new float[]{2.4f, 1.3f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(5);
        return table;
    }

    private void addYesNoRow(PdfPTable table, String question, YesNoDetail detail) {
        if (detail == null) {
            addAnswerTextRow(table, question, "Não informado", false);
            return;
        }
        String answer;
        if (detail.answer()) {
            String extra = NormalizationUtils.trimToNull(detail.details());
            answer = extra != null ? "Sim — " + extra : "Sim";
        } else {
            answer = "Não";
        }
        addAnswerTextRow(table, question, answer, detail.answer());
    }

    private void addBooleanRow(PdfPTable table, String question, boolean value) {
        addAnswerTextRow(table, question, value ? "Sim" : "Não", value);
    }

    private void addAnswerTextRow(PdfPTable table, String question, String answer, boolean highlight) {
        PdfPCell qCell = new PdfPCell(new Phrase(question, FONT_BODY));
        qCell.setBorderColor(COLOR_HAIRLINE);
        qCell.setPadding(5);
        if (highlight) {
            qCell.setBackgroundColor(COLOR_ALERT_BG);
        }
        table.addCell(qCell);

        PdfPCell aCell = new PdfPCell(new Phrase(answer, highlight ? FONT_BODY_BOLD : FONT_BODY));
        aCell.setBorderColor(COLOR_HAIRLINE);
        aCell.setPadding(5);
        if (highlight) {
            aCell.setBackgroundColor(COLOR_YES_BG);
        }
        table.addCell(aCell);
    }

    private static String formatDate(Instant instant) {
        if (instant == null) {
            return "—";
        }
        return DATE_BR.format(instant.atZone(SAO_PAULO));
    }

    private static String formatLocalDate(LocalDate date) {
        return date == null ? "—" : DATE_BR.format(date);
    }

    private static String formatDateTimeBrAndUtc(Instant instant) {
        if (instant == null) {
            return "—";
        }
        return DATETIME_BR.format(instant.atZone(SAO_PAULO))
                + " (UTC: " + DATETIME_BR.format(instant.atZone(ZoneOffset.UTC)) + ")";
    }

    private static String formatPhone(String raw) {
        String digits = NormalizationUtils.digitsOnly(raw);
        if (digits == null) {
            return "—";
        }
        if (digits.length() == 11) {
            return "(" + digits.substring(0, 2) + ") " + digits.substring(2, 7) + "-" + digits.substring(7);
        }
        if (digits.length() == 10) {
            return "(" + digits.substring(0, 2) + ") " + digits.substring(2, 6) + "-" + digits.substring(6);
        }
        return raw;
    }

    private static String formatZipCode(String raw) {
        String digits = NormalizationUtils.digitsOnly(raw);
        if (digits != null && digits.length() == 8) {
            return digits.substring(0, 5) + "-" + digits.substring(5);
        }
        return safeOrDash(raw);
    }

    private static String formatDecimal(BigDecimal value, String suffix) {
        if (value == null) {
            return "—";
        }
        return value.stripTrailingZeros().toPlainString() + suffix;
    }

    private static String formatBmi(BigDecimal weightKg, BigDecimal heightCm) {
        if (weightKg == null || heightCm == null || heightCm.compareTo(BigDecimal.ZERO) <= 0) {
            return "—";
        }
        BigDecimal heightM = heightCm.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        BigDecimal bmi = weightKg.divide(heightM.multiply(heightM), 1, RoundingMode.HALF_UP);
        double v = bmi.doubleValue();
        String cls;
        if (v < 18.5) {
            cls = "Abaixo do peso";
        } else if (v < 25.0) {
            cls = "Peso normal";
        } else if (v < 30.0) {
            cls = "Sobrepeso";
        } else {
            cls = "Obesidade";
        }
        return bmi.toPlainString() + " (" + cls + ")";
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeOrDash(String value) {
        String trimmed = NormalizationUtils.trimToNull(value);
        return trimmed == null ? "—" : trimmed;
    }

    private static String statusLabel(StudentStatus status) {
        if (status == null) {
            return "—";
        }
        return switch (status) {
            case NEW -> "Novo";
            case ACTIVE -> "Ativo";
            case INACTIVE -> "Inativo";
        };
    }

    private static String genderLabel(Gender gender) {
        if (gender == null) {
            return "—";
        }
        return switch (gender) {
            case FEMALE -> "Feminino";
            case MALE -> "Masculino";
            case OTHER -> "Outro";
            case PREFER_NOT_TO_SAY -> "Prefiro não informar";
        };
    }

    private static String primaryGoalLabel(PrimaryGoal goal) {
        if (goal == null) {
            return "—";
        }
        return switch (goal) {
            case MUSCLE_HYPERTROPHY -> "Hipertrofia muscular";
            case WEIGHT_LOSS -> "Emagrecimento";
            case MUSCLE_DEFINITION -> "Definição muscular";
            case PHYSICAL_CONDITIONING -> "Condicionamento físico";
            case STRENGTH_GAIN -> "Ganho de força";
            case HEALTH_AND_QUALITY_OF_LIFE -> "Saúde e qualidade de vida";
            case REHABILITATION_STRENGTHENING -> "Reabilitação / fortalecimento";
            case OTHER -> "Outros";
        };
    }

    private static String sleepQualityLabel(SleepQuality quality) {
        if (quality == null) {
            return "—";
        }
        return switch (quality) {
            case POOR -> "Ruim";
            case REGULAR -> "Regular";
            case GOOD -> "Boa";
            case EXCELLENT -> "Excelente";
        };
    }

    private static String stressLevelLabel(StressLevel level) {
        if (level == null) {
            return "—";
        }
        return switch (level) {
            case LOW -> "Baixo";
            case MODERATE -> "Moderado";
            case HIGH -> "Alto";
            case VERY_HIGH -> "Muito alto";
        };
    }

    private static final class FooterPageEvent extends PdfPageEventHelper {
        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            float y = document.bottom() - 18;
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_LEFT,
                    new Phrase(new Chunk("MK STUDIO • Piracaia — SP • Documento confidencial (LGPD)", FONT_FOOTER)),
                    document.left(),
                    y,
                    0
            );
            ColumnText.showTextAligned(
                    writer.getDirectContent(),
                    Element.ALIGN_RIGHT,
                    new Phrase(new Chunk("Página " + writer.getPageNumber(), FONT_FOOTER)),
                    document.right(),
                    y,
                    0
            );
        }
    }
}
