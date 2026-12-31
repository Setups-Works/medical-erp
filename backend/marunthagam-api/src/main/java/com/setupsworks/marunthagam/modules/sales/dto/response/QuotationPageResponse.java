package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "QuotationPage")
public record QuotationPageResponse(List<QuotationSummaryResponse> items, int page, int size, long totalItems, int totalPages) {
}
