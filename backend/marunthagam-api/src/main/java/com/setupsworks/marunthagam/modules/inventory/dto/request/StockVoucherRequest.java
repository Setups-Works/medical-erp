package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockVoucherNew")
public record StockVoucherRequest(UUID branchId, String direction, String reasonCode, String partyName, String reference, String notes, List<StockVoucherLineRequest> lines) {
}
