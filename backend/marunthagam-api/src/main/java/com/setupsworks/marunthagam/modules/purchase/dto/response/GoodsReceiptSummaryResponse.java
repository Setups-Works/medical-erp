package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GoodsReceiptSummary")
public record GoodsReceiptSummaryResponse(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
        UUID supplierId, String supplierName, String challanNo, String status, int lineCount, String receivedQty,
        String damagedQty, long version) {
}
