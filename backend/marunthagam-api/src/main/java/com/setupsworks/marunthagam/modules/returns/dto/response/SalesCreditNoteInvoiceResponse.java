package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteInvoiceLink")
public record SalesCreditNoteInvoiceResponse(UUID id, String docNo, LocalDate docDate) {
}
