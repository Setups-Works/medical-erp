package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HeldBillLine")
public record HeldBillLineResponse(int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, String qty,
        String freeQty, String mrp, String rate, String discountPct) {
}
