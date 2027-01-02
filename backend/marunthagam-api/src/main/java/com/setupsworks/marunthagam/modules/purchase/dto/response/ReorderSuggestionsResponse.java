package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReorderSuggestions")
public record ReorderSuggestionsResponse(List<ReorderBranchResponse> branches, UUID branchId, int velocityDays, int leadTimeDays,
        int coverDays, boolean canManage, List<ReorderRowResponse> rows) {
}
