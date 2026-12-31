package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "NoBillGoods", description = "A batch this branch sold lately. problem says why it can't come back without its bill; null when it can.")
public record NoBillGoodsResponse(UUID batchId, UUID itemId, String itemName, String batchNo, LocalDate expiryDate, String available,
        String refundEach, LocalDate lastSoldOn, String problem) {
}
