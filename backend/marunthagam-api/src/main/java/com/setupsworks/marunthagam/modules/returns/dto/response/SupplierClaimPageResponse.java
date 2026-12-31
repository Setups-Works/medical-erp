package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "SupplierClaimPage")
public record SupplierClaimPageResponse(List<SupplierClaimSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
