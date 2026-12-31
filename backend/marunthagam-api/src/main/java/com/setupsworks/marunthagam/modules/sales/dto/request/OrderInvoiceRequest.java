package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "OrderInvoiceRequest")
public record OrderInvoiceRequest(UUID pharmacistId, @Size(max = 50) String paymentMode, List<OrderInvoiceLineRequest> lines) {
}
