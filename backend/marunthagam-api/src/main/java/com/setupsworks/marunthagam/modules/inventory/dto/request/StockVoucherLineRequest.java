package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "StockVoucherNewLine")
public record StockVoucherLineRequest(UUID itemId, UUID batchId, String batchNo, LocalDate expiry, String mrp, String unitCost, String qty) {
}
