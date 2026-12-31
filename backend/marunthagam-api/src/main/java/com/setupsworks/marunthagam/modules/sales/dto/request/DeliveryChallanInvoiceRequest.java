package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "DeliveryChallanInvoiceRequest")
public record DeliveryChallanInvoiceRequest(@NotEmpty @Size(max = 50) List<@NotNull UUID> challanIds, UUID pharmacistId, @Size(max = 50) String paymentMode,
        @NotEmpty @Size(max = 500) @Valid List<DeliveryChallanInvoiceLineRequest> lines) {
}
