package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayPage")
public record EwayPageResponse(List<EwayRowResponse> items, EwaySummaryResponse summary, int page, int size, long totalItems, int totalPages) {
}
