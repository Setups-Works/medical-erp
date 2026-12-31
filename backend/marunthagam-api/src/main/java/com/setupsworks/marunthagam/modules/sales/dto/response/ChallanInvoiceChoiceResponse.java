package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ChallanInvoiceChoice")
public record ChallanInvoiceChoiceResponse(UUID id, String docNo, LocalDate docDate, String status, int lineCount, boolean chosen) {
}
