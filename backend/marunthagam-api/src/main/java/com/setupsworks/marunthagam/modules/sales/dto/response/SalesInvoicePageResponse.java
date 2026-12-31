package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and the (not built) actions. */
@Schema(name = "SalesInvoicePage")
public record SalesInvoicePageResponse(List<SalesInvoiceSummaryResponse> items, int page, int size, long totalItems, int totalPages,
        SalesInvoiceTotalsResponse summary, List<SalesInvoiceActionResponse> actions) {
}
