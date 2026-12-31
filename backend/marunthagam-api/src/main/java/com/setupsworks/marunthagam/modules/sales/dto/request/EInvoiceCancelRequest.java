package com.setupsworks.marunthagam.modules.sales.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "EInvoiceCancelRequest")
public record EInvoiceCancelRequest(@NotBlank(message = "Choose why it is cancelled.") @Size(max = 40) String reason, @NotBlank(message = "Write a short note.") @Size(max = 100) String remark) {
}
