package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReturnableInvoice")
public record ReturnableInvoiceResponse(UUID id, String docNo, LocalDate docDate, UUID partyId, String customerName,
        UUID branchId, String branchName, String grandTotal) {
}
