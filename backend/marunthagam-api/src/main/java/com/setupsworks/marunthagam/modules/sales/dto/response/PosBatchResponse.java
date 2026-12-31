package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code suggestedDiscountPct}: set when the batch is close to expiry and the business offers a discount on it (MKT-07). */
@Schema(name = "PosBatch")
public record PosBatchResponse(UUID id, String batchNo, LocalDate expiryDate, String mrp, String rate, String onHandQty,
        String suggestedDiscountPct) {
}
