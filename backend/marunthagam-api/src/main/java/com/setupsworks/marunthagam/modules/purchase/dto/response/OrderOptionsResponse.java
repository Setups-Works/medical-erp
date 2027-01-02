package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the new-order screen needs: the branches the person may order for, the limits, the statuses. */
@Schema(name = "OrderOptions")
public record OrderOptionsResponse(List<PurchaseBranchOptionResponse> branches, int maxLines, int notesMaxLength, int reasonMaxLength,
        List<String> statuses) {
}
