package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "CreateLineRequest")
public record SalesInvoiceLineRequest(@NotNull(message = "Choose a medicine.") UUID itemId,
        @NotNull(message = "Choose a batch.") UUID batchId,
        @NotBlank(message = "Enter quantity.") @Size(max = 13) String qty,
        @Size(max = 6) String discountPct,
        @Size(max = 6) String cashDiscountPct,
        @Size(max = 6) String specialDiscountPct,
        Boolean replacement) {
}
