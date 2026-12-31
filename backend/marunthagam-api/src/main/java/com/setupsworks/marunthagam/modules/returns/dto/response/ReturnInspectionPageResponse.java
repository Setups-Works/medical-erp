package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInspectionPage")
public record ReturnInspectionPageResponse(List<ReturnInspectionLineResponse> items, int page, int size, long totalItems, int totalPages, ReturnInspectionSummaryResponse summary) {
}
