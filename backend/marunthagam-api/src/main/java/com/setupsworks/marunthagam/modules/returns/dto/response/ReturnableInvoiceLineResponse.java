package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnableInvoiceLine")
public record ReturnableInvoiceLineResponse(UUID salesLineId, int lineNo, UUID itemId, String itemName, UUID batchId,
        String batchNo, LocalDate expiryDate, String soldQty, String returnedQty, String returnableQty,
        String rate, String gstRate) {
}
