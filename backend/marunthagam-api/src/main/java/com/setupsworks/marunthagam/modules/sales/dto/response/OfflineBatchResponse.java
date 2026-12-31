package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OfflineBatch")
public record OfflineBatchResponse(UUID id, String batchNo, LocalDate expiryDate, String mrp, String rate, String onHandQty) {
}
