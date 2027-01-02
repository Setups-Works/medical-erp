package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ItemPriceEntry")
public record ItemPriceEntryResponse(Instant at, String batchNo, String branchName, @Schema(description = "Absent: the MRP it came in at") String oldMrp,
        String mrp, String reason) {
}
