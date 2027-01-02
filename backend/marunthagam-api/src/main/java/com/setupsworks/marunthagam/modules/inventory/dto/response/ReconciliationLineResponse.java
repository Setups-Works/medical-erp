package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code difference} = balance minus ledger, signed 4-decimal text. */
@Schema(name = "DriftLine")
public record ReconciliationLineResponse(UUID batchId, UUID itemId, String itemCode, String itemName, String batchNo,
        UUID branchId, String branchName, String balanceQty, String ledgerQty, String difference) {
}
