package com.setupsworks.marunthagam.modules.pricing.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(name = "PriceListCreateRequest")
public record CreatePriceListRequest(@NotBlank @Size(max = 80) String name) {
}
