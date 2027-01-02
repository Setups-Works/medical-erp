package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** One tab: {@code window} is "30", "60", "90" (as configured) or "EXPIRED". */
@Schema(name = "ExpirySummary")
public record ExpirySummaryResponse(String window, long batchCount, String qty, String value) {
}
