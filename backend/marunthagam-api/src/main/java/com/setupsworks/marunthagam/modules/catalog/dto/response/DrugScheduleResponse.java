package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code version} is 0 while nothing is recorded; null values are "not confirmed yet". */
@Schema(name = "DrugSchedule")
public record DrugScheduleResponse(String code, String label, Boolean rxRequired, Boolean registerRequired,
        Integer retentionYears, String source, long itemCount, Instant updatedAt, long version) {
}
