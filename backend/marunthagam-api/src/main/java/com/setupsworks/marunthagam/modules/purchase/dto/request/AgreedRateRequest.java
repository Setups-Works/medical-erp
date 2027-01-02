package com.setupsworks.marunthagam.modules.purchase.dto.request;

import com.setupsworks.marunthagam.modules.purchase.domain.SupplierRateRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Limits follow supplier_item_rate (V202612031400). */
@Schema(name = "AgreedRateRequest")
public record AgreedRateRequest(@NotNull @Pattern(regexp = SupplierRateRules.RATE_PATTERN,
        message = SupplierRateRules.RATE_MESSAGE) String agreedRate) {
}
