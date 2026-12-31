package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary of every invoice in the range (not just this page). */
@Schema(name = "InvoiceCheckPage")
public record InvoiceCheckPageResponse(List<InvoiceCheckResponse> items, int page, int size, long totalItems, int totalPages,
        InvoiceCheckSummaryResponse summary) {
}
