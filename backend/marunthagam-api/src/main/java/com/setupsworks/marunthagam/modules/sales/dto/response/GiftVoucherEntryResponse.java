package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherEntry", description = "kind SALE, RETURN (the value of an exchanged return), REDEEM (paid a bill), REFUND or EXPIRE (moved to income).")
public record GiftVoucherEntryResponse(UUID id, String kind, String amount, String balanceAfter, LocalDate on, String tender, String reference, UUID invoiceId, String docNo, String note) {
}
