package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "CustomerClaimPage")
public record CustomerClaimPageResponse(List<CustomerClaimSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
