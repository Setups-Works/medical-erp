package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "InvoiceChargeRequest")
public record InvoiceChargeRequest(@NotBlank(message = "Choose the kind of charge.") @Size(max = 20) String kind,
        @NotBlank(message = "Enter the charge.") @Size(max = 13) String amount) {
}
