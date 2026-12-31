package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnLine")
public record SalesReturnLineResponse(int lineNo, UUID salesLineId, UUID itemId, String itemName, UUID batchId,
        String batchNo, String qty, String rate, String gstRate, String taxable, String cgst, String sgst,
        String igst, String lineTotal, String restockState,
        @Schema(description = "SALEABLE, DAMAGED or EXPIRED once a pharmacist looked at it") String inspectionResult) {
}
