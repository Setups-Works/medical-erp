package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OrderInvoiced")
public record OrderInvoicedResponse(UUID invoiceId, String invoiceNo, String grandTotal, String remaining, boolean fulfilled) {
}
