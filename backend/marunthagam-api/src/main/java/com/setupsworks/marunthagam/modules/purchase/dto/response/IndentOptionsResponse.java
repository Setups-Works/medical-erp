package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentOptions")
public record IndentOptionsResponse(List<IndentBranchOptionResponse> branches, List<IndentBranchOptionResponse> warehouses, boolean canManage, boolean canConsolidate,
        int maxLines, int notesMaxLength, List<String> statuses) {
}
