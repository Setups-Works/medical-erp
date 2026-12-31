package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanInvoiceBatch")
public record ChallanInvoiceBatchResponse(UUID batchId, String batchNo, LocalDate expiryDate, String onHand, String qty, String freeQty) {
}
