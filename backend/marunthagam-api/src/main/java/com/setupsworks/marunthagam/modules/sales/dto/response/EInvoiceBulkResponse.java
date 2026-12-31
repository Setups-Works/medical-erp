package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceBulk")
public record EInvoiceBulkResponse(List<EInvoiceOutcomeResponse> results, int made, int failed) {
}
