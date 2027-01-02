package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockRequest")
public record StockRequestResponse(UUID id, UUID branchId, String branchName, UUID customerId, String customerName, UUID itemId, String itemName, String qty, String note, String status, boolean shortBookFed, java.time.Instant notifiedAt,
        String notifyChannel, String notifyStatus, java.time.Instant closedAt, String closeReason, java.time.Instant createdAt, long version) {
}
