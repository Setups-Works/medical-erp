package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GrnCheckScan")
public record GrnCheckScanResponse(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, String qty,
        UUID rackId, String rackCode, UUID scannedBy, String scannedByName, Instant scannedAt) {
}
