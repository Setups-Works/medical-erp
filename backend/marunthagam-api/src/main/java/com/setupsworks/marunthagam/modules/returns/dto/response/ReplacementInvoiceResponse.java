package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementInvoiceOption")
public record ReplacementInvoiceResponse(UUID invoiceId, String invoiceNo, LocalDate invoiceDate, List<ReplacementInvoiceItemResponse> items) {
}
