package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateChangePage")
public record RateChangePageResponse(List<RateChangeSummaryResponse> items, int page, int size, long totalItems, int totalPages) {
}
