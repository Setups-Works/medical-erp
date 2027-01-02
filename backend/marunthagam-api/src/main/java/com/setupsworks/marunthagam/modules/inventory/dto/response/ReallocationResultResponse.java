package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReallocationResult")
public record ReallocationResultResponse(List<ReallocationSuggestionResponse> items, boolean cutShort, int shortExpiryDays, int nonMovingDays, int demandWindowDays, int coverDays) {
}
