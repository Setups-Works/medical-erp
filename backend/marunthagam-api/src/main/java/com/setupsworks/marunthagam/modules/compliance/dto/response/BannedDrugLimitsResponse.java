package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BannedDrugLimits")
public record BannedDrugLimitsResponse(int minSearchLength, int defaultPageSize, int maxPageSize, int titleMax, int batchNoMax,
        int referenceNoMax, int sourceNoteMax, int reasonMax, int liftNoteMin, int liftNoteMax) {
}
