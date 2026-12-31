package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnInvoice")
public record PurchaseReturnInvoiceResponse(UUID id, String docNo, String supplierInvoiceNo) {
}
