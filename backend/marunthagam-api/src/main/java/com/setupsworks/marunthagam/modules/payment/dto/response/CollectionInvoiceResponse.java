package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionInvoice", description = "An open posted invoice; money is text with 4 decimals")
public record CollectionInvoiceResponse(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate,
        LocalDate dueDate, String open) {
}
