package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingMrpCheckPage")
public record CeilingMrpCheckPageResponse(String mode, LocalDate asOf, List<CeilingBatchResultResponse> items, int page, int size,
        long totalItems, int totalPages, CeilingMrpSummaryResponse summary) {
}
