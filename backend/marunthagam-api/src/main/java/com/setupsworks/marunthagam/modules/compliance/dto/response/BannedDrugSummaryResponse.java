package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** Counts over the whole list, whatever filter is on. */
@Schema(name = "BannedDrugSummary")
public record BannedDrugSummaryResponse(long activeBanned, long activeRecalled, long lifted) {
}
