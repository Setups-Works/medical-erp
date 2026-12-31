package com.setupsworks.marunthagam.modules.sales.dto.response;

import com.setupsworks.marunthagam.modules.sales.domain.InvoiceListAction;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesInvoiceAction")
public record SalesInvoiceActionResponse(InvoiceListAction key, boolean available, String reason) {
}
