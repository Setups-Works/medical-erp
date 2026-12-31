package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EwayRow")
public record EwayRowResponse(UUID invoiceId, String docNo, LocalDate docDate, String customerName, String buyerGstin, String value, UUID billId, String status, String ewbNo, LocalDate validUntil, long version) {
}
