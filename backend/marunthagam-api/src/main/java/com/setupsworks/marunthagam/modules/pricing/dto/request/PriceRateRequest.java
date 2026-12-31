package com.setupsworks.marunthagam.modules.pricing.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Rupees before GST, as text with up to 4 decimals. */
@Schema(name = "PriceRateRequest")
public record PriceRateRequest(@NotBlank @Size(max = 16) String rate) {
}
