package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesReturnInvoiceLink")
public record SalesReturnInvoiceResponse(UUID id, String docNo, LocalDate docDate) {
}
