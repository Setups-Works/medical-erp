package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "ShortBookCloseRequest")
public record ShortBookCloseRequest(@NotBlank(message = "Choose ordered or closed.") @Size(max = 10) String outcome,
        UUID purchaseOrderId) {
}
