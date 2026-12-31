package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanInvoiceLineRequest")
public record DeliveryChallanInvoiceLineRequest(@NotNull UUID orderLineId, @NotNull UUID batchId, @Size(max = 12) String qty, @Size(max = 12) String freeQty) {
}
