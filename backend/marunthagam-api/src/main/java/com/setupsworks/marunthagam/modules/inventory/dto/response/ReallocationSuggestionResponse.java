package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReallocationSuggestion")
public record ReallocationSuggestionResponse(String id, UUID fromBranchId, String fromBranchName, UUID toBranchId, String toBranchName, boolean toWarehouse, UUID itemId,
        String itemName, String reason, String qty, String onHandFrom, String onHandTo, String soldPerDayTo, java.time.LocalDate earliestExpiry, long daysToExpiry) {
}
