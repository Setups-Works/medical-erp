package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Not paged: the window is capped, and rows are one per HSN, unit and rate. */
@Schema(name = "HsnSummary")
public record HsnSummaryResponse(LocalDate from, LocalDate to, UUID companyId, UUID branchId, List<HsnSummaryRowResponse> items,
        HsnSummaryTotalsResponse totals) {
}
