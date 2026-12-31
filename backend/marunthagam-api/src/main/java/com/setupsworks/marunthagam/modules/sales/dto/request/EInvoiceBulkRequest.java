package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceBulkRequest")
public record EInvoiceBulkRequest(List<UUID> invoiceIds) {
}
