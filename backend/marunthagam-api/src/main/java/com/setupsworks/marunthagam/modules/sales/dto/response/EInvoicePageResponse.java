package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoicePage")
public record EInvoicePageResponse(List<EInvoiceRowResponse> items, EInvoiceSummaryResponse summary, int page, int size, long totalItems, int totalPages) {
}
