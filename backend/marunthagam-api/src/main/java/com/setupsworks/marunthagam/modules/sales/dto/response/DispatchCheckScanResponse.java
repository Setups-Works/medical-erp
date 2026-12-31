package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DispatchCheckScan")
public record DispatchCheckScanResponse(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, String qty,
        UUID scannedBy, String scannedByName, Instant scannedAt) {
}
