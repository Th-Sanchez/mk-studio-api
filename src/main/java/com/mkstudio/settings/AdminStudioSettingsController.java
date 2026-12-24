package com.mkstudio.settings;

import com.mkstudio.settings.dto.PlanTemplateRequest;
import com.mkstudio.settings.dto.PlanTemplateResponse;
import com.mkstudio.settings.dto.StudioSettingsResponse;
import com.mkstudio.settings.dto.UpdateStudioSettingsRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/settings")
public class AdminStudioSettingsController {

    private final StudioSettingsService settingsService;

    public AdminStudioSettingsController(StudioSettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    public StudioSettingsResponse getSettings() {
        return settingsService.getSettings();
    }

    @PutMapping
    public StudioSettingsResponse updateSettings(@Valid @RequestBody UpdateStudioSettingsRequest request) {
        return settingsService.updateSettings(request);
    }

    @GetMapping("/plans")
    public List<PlanTemplateResponse> listPlanTemplates(
            @RequestParam(defaultValue = "false") boolean onlyActive
    ) {
        return settingsService.listPlanTemplates(onlyActive);
    }

    @PostMapping("/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanTemplateResponse createPlanTemplate(@Valid @RequestBody PlanTemplateRequest request) {
        return settingsService.createPlanTemplate(request);
    }

    @PutMapping("/plans/{id}")
    public PlanTemplateResponse updatePlanTemplate(
            @PathVariable UUID id,
            @Valid @RequestBody PlanTemplateRequest request
    ) {
        return settingsService.updatePlanTemplate(id, request);
    }

    @DeleteMapping("/plans/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePlanTemplate(@PathVariable UUID id) {
        settingsService.deletePlanTemplate(id);
    }
}
