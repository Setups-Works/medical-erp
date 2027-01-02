package com.setupsworks.marunthagam.modules.purchase.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "PurchaseReverseRequest")
public record PurchaseReverseRequest(@NotBlank(message = "Say why.") @Size(max = 200) String reason) {
}
