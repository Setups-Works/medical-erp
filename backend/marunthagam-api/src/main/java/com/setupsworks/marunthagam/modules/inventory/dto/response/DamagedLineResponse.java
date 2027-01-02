package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Quantities and money are decimal text with 4 decimals; unitCost and value are null when no cost is known. */
@Schema(name = "DamagedLine")
public record DamagedLineResponse(UUID batchId, UUID itemId, UUID branchId, String itemCode, String itemName, String branchName, String batchNo,
        LocalDate expiryDate, String damagedQty, String claimedQty, String unclaimedQty, String unitCost,
        String value, Instant lastDamagedAt) {
}
