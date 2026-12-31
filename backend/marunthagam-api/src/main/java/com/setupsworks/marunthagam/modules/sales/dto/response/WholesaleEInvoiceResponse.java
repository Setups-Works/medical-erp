package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WholesaleEInvoice")
public record WholesaleEInvoiceResponse(boolean applicable, boolean enabled, String provider, String irn, String ackNo, java.time.Instant ackAt, String signedQr, String issuedBy, boolean canGenerate, String reason,
        java.time.Instant cancelledAt, String cancelReason, boolean canCancel, java.time.Instant cancelUntil, List<EInvoiceCancelReasonResponse> cancelReasons) {
}
