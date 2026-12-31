package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the record-a-claim screen needs: the branches the person may use, the types, the limits, the statuses. */
@Schema(name = "CustomerClaimOptions")
public record CustomerClaimOptionsResponse(List<CustomerClaimBranchResponse> branches, List<CustomerClaimTypeResponse> types, int maxLines,
        int notesMaxLength, int lineNotesMaxLength, int batchNoMaxLength, int invoiceRefMaxLength,
        int reasonMaxLength, int creditNoteNoMaxLength, List<String> statuses, CustomerClaimPolicyResponse policy) {
}
