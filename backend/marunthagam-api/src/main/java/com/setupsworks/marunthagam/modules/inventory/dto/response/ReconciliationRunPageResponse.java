package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReconciliationRunPage")
public record ReconciliationRunPageResponse(List<ReconciliationRunResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
