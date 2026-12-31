package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The Medicine list's filters: manufacturers and dosage forms in use, and the schedule list. */
@Schema(name = "ItemListOptions")
public record ItemListOptionsResponse(List<ManufacturerOptionResponse> manufacturers, List<String> dosageForms,
        List<ScheduleOptionResponse> schedules) {
}
