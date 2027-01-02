package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PurchaseEntryLine")
public record PurchaseEntryLineResponse(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
        String expiry, String qty, String freeQty, String rate, String mrp, String ptr, String pts,
        String sellingRate, String schemePct, String discountPct, String cashDiscountPct, String specialDiscountPct,
        String gstRate, String taxable, String cgst,
        String sgst, String igst, String total) {
}
