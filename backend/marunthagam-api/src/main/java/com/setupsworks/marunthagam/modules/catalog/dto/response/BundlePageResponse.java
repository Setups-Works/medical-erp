package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the tab counts (for the search, whatever the active filter). */
@Schema(name = "BundlePage")
public record BundlePageResponse(List<BundleResponse> items, int page, int size, long totalItems, int totalPages,
        Counts counts) {

    @Schema(name = "BundleCounts")
    public record Counts(long active, long inactive) {
    }
}
