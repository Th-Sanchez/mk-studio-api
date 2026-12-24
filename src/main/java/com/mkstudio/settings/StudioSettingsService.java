package com.mkstudio.settings;

import com.mkstudio.common.NormalizationUtils;
import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.settings.dto.PlanTemplateRequest;
import com.mkstudio.settings.dto.PlanTemplateResponse;
import com.mkstudio.settings.dto.StudioSettingsResponse;
import com.mkstudio.settings.dto.UpdateStudioSettingsRequest;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioSettingsService {

    private final StudioSettingsRepository settingsRepository;
    private final StudioPlanTemplateRepository planRepository;
    private final int fallbackCancellationNoticeHours;
    private final int fallbackReassessmentDueDays;
    private final String fallbackTimezone;

    @Autowired
    public StudioSettingsService(
            StudioSettingsRepository settingsRepository,
            StudioPlanTemplateRepository planRepository,
            @Value("${app.credits.cancellation-notice-hours:12}") int fallbackCancellationNoticeHours,
            @Value("${app.assessment.reassessment-due-days:60}") int fallbackReassessmentDueDays,
            @Value("${app.credits.timezone:America/Sao_Paulo}") String fallbackTimezone
    ) {
        this.settingsRepository = settingsRepository;
        this.planRepository = planRepository;
        this.fallbackCancellationNoticeHours = Math.max(0, fallbackCancellationNoticeHours);
        this.fallbackReassessmentDueDays = Math.max(7, fallbackReassessmentDueDays);
        this.fallbackTimezone = (fallbackTimezone == null || fallbackTimezone.isBlank())
                ? "America/Sao_Paulo"
                : fallbackTimezone.trim();
    }

    @Transactional(readOnly = true)
    public StudioSettingsResponse getSettings() {
        StudioSettings entity = settingsRepository.findById(StudioSettings.SINGLETON_ID)
                .orElseGet(this::buildDefaultSettings);
        return toResponse(entity);
    }

    @Transactional
    public StudioSettingsResponse updateSettings(UpdateStudioSettingsRequest request) {
        if (!request.closingTime().isAfter(request.openingTime())) {
            throw new IllegalArgumentException("O horário de fechamento deve ser posterior ao horário de abertura.");
        }

        List<DayOfWeek> normalizedDays = request.operatingDays().stream()
                .distinct()
                .sorted(Comparator.comparingInt(DayOfWeek::getValue))
                .toList();

        StudioSettings entity = settingsRepository.findById(StudioSettings.SINGLETON_ID)
                .orElseGet(this::buildDefaultSettings);
        entity.setId(StudioSettings.SINGLETON_ID);
        entity.setStudioName(request.studioName().trim());
        entity.setOpeningTime(request.openingTime());
        entity.setClosingTime(request.closingTime());
        entity.setDefaultSessionDurationMinutes(request.defaultSessionDurationMinutes());
        entity.setOperatingDays(normalizedDays.stream().map(Enum::name).collect(Collectors.joining(",")));
        entity.setCancellationNoticeHours(request.cancellationNoticeHours());
        entity.setReassessmentDueDays(request.reassessmentDueDays());

        return toResponse(settingsRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public int getCancellationNoticeHours() {
        return settingsRepository.findById(StudioSettings.SINGLETON_ID)
                .map(StudioSettings::getCancellationNoticeHours)
                .orElse(fallbackCancellationNoticeHours);
    }

    @Transactional(readOnly = true)
    public int getReassessmentDueDays() {
        return settingsRepository.findById(StudioSettings.SINGLETON_ID)
                .map(StudioSettings::getReassessmentDueDays)
                .orElse(fallbackReassessmentDueDays);
    }

    @Transactional(readOnly = true)
    public List<PlanTemplateResponse> listPlanTemplates(boolean onlyActive) {
        List<StudioPlanTemplate> list = onlyActive
                ? planRepository.findAllByActiveTrueOrderByDisplayOrderAscNameAsc()
                : planRepository.findAllByOrderByDisplayOrderAscNameAsc();
        return list.stream().map(PlanTemplateResponse::from).toList();
    }

    @Transactional
    public PlanTemplateResponse createPlanTemplate(PlanTemplateRequest request) {
        StudioPlanTemplate entity = new StudioPlanTemplate();
        applyPlanRequest(entity, request);
        return PlanTemplateResponse.from(planRepository.save(entity));
    }

    @Transactional
    public PlanTemplateResponse updatePlanTemplate(UUID id, PlanTemplateRequest request) {
        StudioPlanTemplate entity = planRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plano do catálogo não encontrado."));
        applyPlanRequest(entity, request);
        return PlanTemplateResponse.from(planRepository.save(entity));
    }

    @Transactional
    public void deletePlanTemplate(UUID id) {
        StudioPlanTemplate entity = planRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Plano do catálogo não encontrado."));
        planRepository.delete(entity);
    }

    private void applyPlanRequest(StudioPlanTemplate entity, PlanTemplateRequest request) {
        entity.setName(request.name().trim());
        entity.setMonthlyFeeCents(request.monthlyFeeCents());
        entity.setDefaultDueDay(request.defaultDueDay().shortValue());
        entity.setWeeklyFrequency(request.weeklyFrequency() != null ? request.weeklyFrequency().shortValue() : null);
        entity.setDescription(NormalizationUtils.trimToNull(request.description()));
        entity.setActive(request.active() == null || request.active());
        entity.setDisplayOrder(request.displayOrder() != null ? request.displayOrder() : 0);
    }

    private StudioSettings buildDefaultSettings() {
        StudioSettings defaults = new StudioSettings();
        defaults.setId(StudioSettings.SINGLETON_ID);
        defaults.setStudioName("MK Studio Personal Training");
        defaults.setOpeningTime(LocalTime.of(6, 0));
        defaults.setClosingTime(LocalTime.of(21, 0));
        defaults.setDefaultSessionDurationMinutes(60);
        defaults.setOperatingDays("MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY");
        defaults.setCancellationNoticeHours(fallbackCancellationNoticeHours);
        defaults.setReassessmentDueDays(fallbackReassessmentDueDays);
        defaults.setTimezone(fallbackTimezone);
        return defaults;
    }

    private static StudioSettingsResponse toResponse(StudioSettings entity) {
        List<DayOfWeek> days = Arrays.stream(entity.getOperatingDays().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(DayOfWeek::valueOf)
                .sorted(Comparator.comparingInt(DayOfWeek::getValue))
                .toList();

        return new StudioSettingsResponse(
                entity.getStudioName(),
                entity.getOpeningTime(),
                entity.getClosingTime(),
                entity.getDefaultSessionDurationMinutes(),
                days,
                entity.getCancellationNoticeHours(),
                entity.getReassessmentDueDays(),
                entity.getTimezone(),
                entity.getUpdatedAt()
        );
    }
}
