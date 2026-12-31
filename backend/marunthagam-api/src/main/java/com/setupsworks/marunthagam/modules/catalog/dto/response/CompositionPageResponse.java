package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "CompositionPage")
public record CompositionPageResponse(List<CompositionResponse> items, int page, int size, long totalItems,
        int totalPages) {
}
