package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NonMovingRow")
public record NonMovingRowResponse(UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String classification, String onHand, String value, LocalDate nearestExpiry,
        long daysHeld, LocalDate lastSale, Long daysSinceLastSale, String soldInWindow, String daysOfCover) {
}
