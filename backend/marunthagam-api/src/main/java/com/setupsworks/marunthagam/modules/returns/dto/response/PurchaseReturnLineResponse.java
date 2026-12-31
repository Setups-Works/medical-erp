package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnLine")
public record PurchaseReturnLineResponse(int lineNo, UUID itemId, String itemCode, String itemName, UUID batchId, String batchNo,
        LocalDate expiryDate, String qty, String rate, String taxable, String gstRate, String cgst, String sgst,
        String igst, String lineTotal) {
}
