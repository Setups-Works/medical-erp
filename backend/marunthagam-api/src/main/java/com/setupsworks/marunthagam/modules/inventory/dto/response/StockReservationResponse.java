package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockReservationRow")
public record StockReservationResponse(UUID id, UUID branchId, String branchName, UUID itemId, String itemCode, String itemName, String qty, String sourceType, UUID sourceId, String reference, String status,
        LocalDate expiresOn, Instant reservedAt, Instant releasedAt, String releaseReason, String onHand, String reservedTotal, String available, boolean overReserved, long version) {
}
