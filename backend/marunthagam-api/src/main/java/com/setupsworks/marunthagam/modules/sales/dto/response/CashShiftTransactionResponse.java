package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CashShiftTransaction")
public record CashShiftTransactionResponse(UUID invoiceId, String docNo, Instant postedAt, String customerName, String total, String cash, String paymentLabel) {
}
