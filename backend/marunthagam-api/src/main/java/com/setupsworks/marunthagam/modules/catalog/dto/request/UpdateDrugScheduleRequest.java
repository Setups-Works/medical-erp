package com.setupsworks.marunthagam.modules.catalog.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The whole set of values; a missing one means not confirmed yet. Limits follow schedule_rule (V202612012000): retention
 * 0 to 100 years (a sanity bound), source up to 300 characters.
 */
@Schema(name = "ScheduleRuleRequest")
public record UpdateDrugScheduleRequest(Boolean rxRequired, Boolean registerRequired,
        @Min(0) @Max(100) Integer retentionYears,
        @Size(max = 300) @Pattern(regexp = "[^\\p{Cntrl}]*") String source) {
}
