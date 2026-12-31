package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "ReverseRequest")
public record ReverseAdjustmentRequest(@NotBlank(message = "Say why it is reversed.") @Size(max = 200) String reason) {
}
