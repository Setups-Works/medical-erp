package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PodPage")
public record PodPageResponse(List<PodRowResponse> items, PodSummaryResponse summary, int page, int size, long totalItems, int totalPages) {
}
