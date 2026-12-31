package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SupplierClaimLine")
public record SupplierClaimLineResponse(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
        LocalDate expiryDate, boolean expired, String qty, String rate, String amount, String notes) {
}
