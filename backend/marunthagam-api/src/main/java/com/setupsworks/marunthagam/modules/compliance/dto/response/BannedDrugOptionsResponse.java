package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the screen needs that is data, not code. {@code mode}: ENFORCED, billing and purchase refuse what the list covers. */
@Schema(name = "BannedDrugOptions")
public record BannedDrugOptionsResponse(List<BannedDrugChoiceResponse> kinds, List<BannedDrugChoiceResponse> statuses, BannedDrugLimitsResponse limits, String mode) {
}
