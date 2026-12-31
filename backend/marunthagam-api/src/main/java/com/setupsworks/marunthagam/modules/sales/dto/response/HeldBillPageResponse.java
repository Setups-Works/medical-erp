package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the strip, the actions and the limits the page needs. */
@Schema(name = "HeldBillPage")
public record HeldBillPageResponse(List<HeldBillSummaryResponse> items, int page, int size, long totalItems, int totalPages,
        HeldBillCountsResponse summary, List<HeldBillActionResponse> actions, HeldBillLimitsResponse limits) {
}
