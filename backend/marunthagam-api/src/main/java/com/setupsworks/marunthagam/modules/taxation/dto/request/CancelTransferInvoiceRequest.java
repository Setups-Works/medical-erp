package com.setupsworks.marunthagam.modules.taxation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "TransferInvoiceCancelRequest")
public record CancelTransferInvoiceRequest(@NotBlank @Size(max = 200) String reason) {
}
