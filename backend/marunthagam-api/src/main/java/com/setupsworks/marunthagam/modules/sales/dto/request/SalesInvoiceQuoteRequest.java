package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** An invoice being typed. A line may still have quantity 0, and there may be no line yet. */
@Schema(name = "SalesInvoiceQuoteRequest")
public record SalesInvoiceQuoteRequest(UUID partyId, @NotNull(message = "Choose a branch.") UUID branchId,
        @NotBlank(message = "Choose the sale type.") @Size(max = 10) String saleType,
        @Size(max = 12) String tcsAmount,
        @NotNull @Size(max = 500) List<@Valid SalesInvoiceLineRequest> lines,
        @Size(max = 10) List<@Valid InvoiceChargeRequest> charges) {
}
