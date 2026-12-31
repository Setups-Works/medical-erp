package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the screens need: the filters, and for a new return the person's branches and the limits. */
@Schema(name = "ReturnOptions")
public record PurchaseReturnOptionsResponse(List<PurchaseReturnReasonResponse> reasons, List<String> statuses, List<PurchaseReturnBranchResponse> branches,
        int maxLines, int notesMaxLength, int cancelReasonMaxLength) {
}
