package com.mkstudio.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mkstudio.common.ResourceNotFoundException;
import com.mkstudio.settings.dto.PlanTemplateRequest;
import com.mkstudio.settings.dto.PlanTemplateResponse;
import com.mkstudio.settings.dto.StudioSettingsResponse;
import com.mkstudio.settings.dto.UpdateStudioSettingsRequest;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StudioSettingsServiceTest {

    @Mock
    private StudioSettingsRepository settingsRepository;

    @Mock
    private StudioPlanTemplateRepository planRepository;

    private StudioSettingsService service;

    @BeforeEach
    void setUp() {
        service = new StudioSettingsService(settingsRepository, planRepository, 12, 60, "America/Sao_Paulo");
    }

    @Test
    void returnsDefaultsAndUpdatesSettingsWithNormalizedDaysAndTimeValidation() {
        when(settingsRepository.findById(StudioSettings.SINGLETON_ID)).thenReturn(Optional.empty());
        StudioSettingsResponse defaults = service.getSettings();
        assertThat(defaults.cancellationNoticeHours()).isEqualTo(12);
        assertThat(defaults.reassessmentDueDays()).isEqualTo(60);
        assertThat(defaults.defaultSessionDurationMinutes()).isEqualTo(60);

        // Invalid closing time
        assertThatThrownBy(() -> service.updateSettings(new UpdateStudioSettingsRequest(
                "MK Studio",
                LocalTime.of(18, 0),
                LocalTime.of(18, 0),
                60,
                List.of(DayOfWeek.MONDAY),
                12,
                60
        ))).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("posterior");

        when(settingsRepository.save(any(StudioSettings.class))).thenAnswer(inv -> inv.getArgument(0));
        StudioSettingsResponse updated = service.updateSettings(new UpdateStudioSettingsRequest(
                "  MK Studio Piracaia  ",
                LocalTime.of(5, 30),
                LocalTime.of(22, 0),
                50,
                List.of(DayOfWeek.FRIDAY, DayOfWeek.MONDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY),
                24,
                45
        ));

        assertThat(updated.studioName()).isEqualTo("MK Studio Piracaia");
        assertThat(updated.defaultSessionDurationMinutes()).isEqualTo(50);
        assertThat(updated.cancellationNoticeHours()).isEqualTo(24);
        assertThat(updated.reassessmentDueDays()).isEqualTo(45);
        assertThat(updated.operatingDays()).containsExactly(
                DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY
        );
    }

    @Test
    void managesPlanTemplateCrudAndValidatesNotFound() {
        UUID id = UUID.randomUUID();
        when(planRepository.save(any(StudioPlanTemplate.class))).thenAnswer(inv -> {
            StudioPlanTemplate p = inv.getArgument(0);
            if (p.getId() == null) p.setId(id);
            return p;
        });

        PlanTemplateResponse created = service.createPlanTemplate(new PlanTemplateRequest(
                "Plano 3x/semana", 42000, 10, 3, "Acesso integral", true, 1
        ));
        assertThat(created.id()).isEqualTo(id);
        assertThat(created.monthlyFeeCents()).isEqualTo(42000);
        assertThat(created.weeklyFrequency()).isEqualTo(3);

        StudioPlanTemplate existing = new StudioPlanTemplate();
        existing.setId(id);
        when(planRepository.findById(id)).thenReturn(Optional.of(existing));

        PlanTemplateResponse edited = service.updatePlanTemplate(id, new PlanTemplateRequest(
                "Plano 3x Premium", 45000, 15, 3, "Atualizado", false, 2
        ));
        assertThat(edited.name()).isEqualTo("Plano 3x Premium");
        assertThat(edited.active()).isFalse();

        service.deletePlanTemplate(id);
        verify(planRepository).delete(existing);

        UUID missingId = UUID.randomUUID();
        when(planRepository.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deletePlanTemplate(missingId))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
