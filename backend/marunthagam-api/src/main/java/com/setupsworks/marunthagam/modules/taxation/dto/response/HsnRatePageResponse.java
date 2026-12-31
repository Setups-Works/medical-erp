package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope. */
@Schema(name = "HsnRatePage")
public record HsnRatePageResponse(List<HsnRateResponse> items, int page, int size, long totalItems, int totalPages) {
}
