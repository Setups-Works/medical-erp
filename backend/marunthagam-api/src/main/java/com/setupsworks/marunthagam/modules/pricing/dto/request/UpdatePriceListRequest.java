package com.setupsworks.marunthagam.modules.pricing.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "PriceListUpdateRequest")
public record UpdatePriceListRequest(@NotBlank @Size(max = 80) String name, @NotNull Boolean active) {
}
