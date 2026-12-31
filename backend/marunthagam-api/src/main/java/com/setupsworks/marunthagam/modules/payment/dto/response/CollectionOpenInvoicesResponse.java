package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CollectionOpenInvoices")
public record CollectionOpenInvoicesResponse(UUID customerId, String customerName, List<Invoice> items) {

    /** {@code onSheet}: the open sheet it is already on; null when free. */
    @Schema(name = "CollectionOpenInvoice")
    public record Invoice(UUID invoiceId, UUID branchId, String docNo, LocalDate docDate, LocalDate dueDate,
            String open, String onSheet) {
    }
}
