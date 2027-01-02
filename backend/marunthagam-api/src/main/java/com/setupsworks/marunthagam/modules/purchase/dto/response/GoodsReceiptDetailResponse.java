package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GoodsReceiptDetail")
public record GoodsReceiptDetailResponse(UUID id, UUID branchId, String branchName, UUID fyId, String docNo,
        LocalDate docDate, GoodsReceiptSupplierResponse supplier, String challanNo, LocalDate challanDate, String notes,
        String status, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
        String receivedQty, String damagedQty, List<GoodsReceiptLineResponse> lines, List<GoodsReceiptOrderResponse> orders) {
}
