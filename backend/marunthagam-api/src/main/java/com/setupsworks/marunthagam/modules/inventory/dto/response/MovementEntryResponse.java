package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code qtyChange} is signed text with 4 dp ("-3.0000"); {@code sourceNo} is the document number when known. */
@Schema(name = "MovementEntry")
public record MovementEntryResponse(UUID id, Instant occurredAt, String movementType, String qtyChange, UUID batchId,
        String batchNo, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
        String sourceType, UUID sourceId, String sourceNo) {
}
