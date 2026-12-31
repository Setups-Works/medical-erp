package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceBulkResult")
public record EInvoiceOutcomeResponse(UUID invoiceId, String docNo, boolean ok, String irn, String code, String message) {
}
