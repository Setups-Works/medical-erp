package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the counts of the whole (searched, branch-filtered) list. */
@Schema(name = "PharmacistPage")
public record PharmacistPageResponse(List<PharmacistResponse> items, int page, int size, long totalItems, int totalPages,
        Summary summary) {

    @Schema(name = "PharmacistSummary")
    public record Summary(long active, long inactive, long expiring, long expired) {
    }
}
