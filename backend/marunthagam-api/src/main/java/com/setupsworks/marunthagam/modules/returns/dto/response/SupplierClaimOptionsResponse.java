package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the raise-a-claim screen needs: the branches the person may use, the types, the limits, the statuses. */
@Schema(name = "SupplierClaimOptions")
public record SupplierClaimOptionsResponse(List<SupplierClaimBranchResponse> branches, List<SupplierClaimTypeResponse> types, int maxLines,
        int notesMaxLength, int lineNotesMaxLength, int batchNoMaxLength, int reasonMaxLength,
        int creditNoteNoMaxLength, List<String> statuses) {
}
