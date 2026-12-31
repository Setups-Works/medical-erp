package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceSummary")
public record EInvoiceSummaryResponse(long pending, long made, long notRegistered, boolean enabled, boolean applicable, String provider, int thresholdCrore, int turnoverCrore, boolean canMake, long cancelled) {
}
