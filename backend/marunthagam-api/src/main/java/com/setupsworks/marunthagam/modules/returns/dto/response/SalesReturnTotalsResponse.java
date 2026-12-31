package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnTotals")
public record SalesReturnTotalsResponse(long returnCount, String netTotal, long draftCount) {
}
