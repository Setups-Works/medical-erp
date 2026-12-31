package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "SupplierPage")
public record SupplierPageResponse(List<SupplierSummaryResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
