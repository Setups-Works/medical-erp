package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "PurchaseOrderLineRequest")
public record PurchaseOrderLineRequest(
        @NotNull UUID itemId,
        @NotNull @Pattern(regexp = PurchaseOrderRules.QTY_PATTERN, message = PurchaseOrderRules.QTY_MESSAGE)
        @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
        @NotNull @Pattern(regexp = PurchaseOrderRules.RATE_PATTERN, message = PurchaseOrderRules.RATE_MESSAGE)
        @Schema(description = "Expected rate before GST, decimal text, e.g. \"98.5\"") String rate) {
}
