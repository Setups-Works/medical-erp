package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "OrderInvoiceLineRequest")
public record OrderInvoiceLineRequest(UUID orderLineId, UUID batchId, @Size(max = 12) String qty, @Size(max = 12) String freeQty) {
}
