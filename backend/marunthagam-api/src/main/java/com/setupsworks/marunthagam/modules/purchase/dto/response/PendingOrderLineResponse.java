package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PendingOrderLine")
public record PendingOrderLineResponse(UUID orderLineId, UUID orderId, String orderNo, LocalDate orderDate,
        LocalDate expectedDate, UUID supplierId, String supplierName, UUID branchId, String branchName, UUID itemId,
        String itemCode, String itemName, String orderedQty, String receivedQty, String pendingQty, String rate) {
}
