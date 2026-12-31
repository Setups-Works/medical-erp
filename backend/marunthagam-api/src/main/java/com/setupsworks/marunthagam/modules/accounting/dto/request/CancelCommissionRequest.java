package com.setupsworks.marunthagam.modules.accounting.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "CommissionCancelRequest")
public record CancelCommissionRequest(@NotBlank @Size(max = 200) String reason) {
}
