package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ShortBookEntry")
public record ShortBookEntryResponse(UUID id, UUID itemId, String itemCode, String itemName, String qty, String note,
        String status, UUID purchaseOrderId, java.time.Instant createdAt, long version) {
}
