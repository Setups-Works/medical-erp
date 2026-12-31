package com.setupsworks.marunthagam.modules.sales.dto.response;

import com.setupsworks.marunthagam.modules.sales.domain.InvoiceAction;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceDetailAction")
public record SalesInvoiceDetailActionResponse(InvoiceAction key, boolean available, String reason) {
}
