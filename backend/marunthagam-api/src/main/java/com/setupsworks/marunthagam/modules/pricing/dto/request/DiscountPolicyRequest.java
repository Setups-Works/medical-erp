package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DiscountPolicyRequest")
public record DiscountPolicyRequest(@NotNull UUID itemId, UUID partyId,
        @NotBlank @Size(max = 6) @Pattern(regexp = "^\\d{1,3}(\\.\\d{1,2})?$") String discountPct) {
}
