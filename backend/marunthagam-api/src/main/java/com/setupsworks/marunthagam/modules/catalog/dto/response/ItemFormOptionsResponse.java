package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** Lists for the medicine form: every active manufacturer, dosage forms in use, the schedule list. */
@Schema(name = "ItemFormOptions")
public record ItemFormOptionsResponse(List<ManufacturerOptionResponse> manufacturers, List<String> dosageForms,
        List<ScheduleOptionResponse> schedules) {
}
