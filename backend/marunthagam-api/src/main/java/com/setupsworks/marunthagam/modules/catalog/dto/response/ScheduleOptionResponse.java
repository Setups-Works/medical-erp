package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** A drug schedule to pick. */
@Schema(name = "ScheduleOption")
public record ScheduleOptionResponse(String code, String label) {
}
