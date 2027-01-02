package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "MrpRevisionLine")
public record MrpRevisionLineResponse(UUID batchId, String branchName, String batchNo, String oldMrp, String newMrp, String oldPtr, String newPtr,
        @Schema(description = "On hand when the price changed: packs to relabel") String qtyOnHand,
        @Schema(description = "False: the branch already had this batch at the new MRP, so it was left alone") boolean changed) {
}
