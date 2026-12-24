package com.mkstudio.settings;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudioPlanTemplateRepository extends JpaRepository<StudioPlanTemplate, UUID> {

    List<StudioPlanTemplate> findAllByOrderByDisplayOrderAscNameAsc();

    List<StudioPlanTemplate> findAllByActiveTrueOrderByDisplayOrderAscNameAsc();
}
