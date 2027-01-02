package com.setupsworks.marunthagam.modules.inventory.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the counts for the two tabs. */
@Schema(name = "BatchCategoryPage")
public record BatchCategoryPageResponse(List<BatchCategoryResponse> items, int page, int size, long totalItems, int totalPages,
        BatchCategoryCountsResponse counts) {
}
