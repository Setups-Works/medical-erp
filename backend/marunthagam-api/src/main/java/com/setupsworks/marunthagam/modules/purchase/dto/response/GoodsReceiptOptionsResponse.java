package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the receive screen needs: the branches the person may receive at, the limits, the statuses. */
@Schema(name = "GoodsReceiptOptions")
public record GoodsReceiptOptionsResponse(List<PurchaseBranchOptionResponse> branches, int maxLines, int notesMaxLength,
        int lineNotesMaxLength, int challanNoMaxLength, int batchNoMaxLength, int reasonMaxLength,
        List<String> statuses, int maxOrders) {
}
