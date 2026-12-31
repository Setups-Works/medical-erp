package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What the screens need, never hard-coded in them: the reasons, statuses, restock marks and settle modes, and the
 * limits of a new return.
 */
@Schema(name = "SalesReturnOptions")
public record SalesReturnOptionsResponse(List<SalesReturnReasonResponse> reasons, List<String> statuses, List<String> restockStates,
        int maxLines, int invoiceSearchLimit, int notesMaxLength, int cancelReasonMaxLength, List<SalesReturnSettleResponse> settleModes,
        @Schema(description = "The shop takes medicines back without the bill (setting returns.no_bill_allowed)") boolean noBillAllowed,
        @Schema(description = "Then only what was sold in these days") int noBillDays,
        @Schema(description = "The branches the person works at") List<SalesReturnBranchResponse> branches) {
}
