package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A line of a draft, with the batch and its stock now. */
@Schema(name = "SalesInvoiceDraftLine")
public record SalesInvoiceDraftLineResponse(UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiryDate, String mrp,
        String onHand, String qty, String freeQty, String discountPct, String cashDiscountPct, String specialDiscountPct, boolean replacement) {
}
