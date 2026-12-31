package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteTotals")
public record SalesCreditNoteTotalsResponse(long noteCount, String netTotal, long draftCount) {
}
