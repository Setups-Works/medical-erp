package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** One page of bulk updates (API_GUIDELINES.md page envelope). */
@Schema(name = "BulkJobPage")
public record BulkUpdatePageResponse(List<BulkUpdateResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
