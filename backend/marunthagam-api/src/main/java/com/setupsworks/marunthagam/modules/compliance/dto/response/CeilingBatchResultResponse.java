package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingBatchResult")
public record CeilingBatchResultResponse(UUID itemId, String itemName, UUID batchId, UUID branchId, String branchName,
        String batchNo, LocalDate expiryDate, String qty, String mrp, String gstRate, String mrpExGst,
        String ceilingPrice, String excess, String result) {
}
