package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "EInvoiceRow")
public record EInvoiceRowResponse(UUID id, String docNo, LocalDate docDate, String customerName, String buyerGstin, String grandTotal, String status, String irn, java.time.Instant ackAt, String provider) {
}
