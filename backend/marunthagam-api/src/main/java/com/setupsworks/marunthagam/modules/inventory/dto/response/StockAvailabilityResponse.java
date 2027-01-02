package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockAvailabilityRow")
public record StockAvailabilityResponse(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String onHand, String reserved, String available, boolean overReserved, long claims) {
}
