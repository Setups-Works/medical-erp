package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceCancelReason")
public record EInvoiceCancelReasonResponse(String code, String label) {
}
