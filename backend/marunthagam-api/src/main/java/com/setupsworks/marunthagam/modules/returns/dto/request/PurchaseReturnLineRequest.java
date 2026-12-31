package com.setupsworks.marunthagam.modules.returns.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "PurchaseReturnLineRequest")
public record PurchaseReturnLineRequest(
        @NotNull UUID batchId,
        @NotNull @Pattern(regexp = PurchaseReturnRules.QTY_PATTERN, message = PurchaseReturnRules.QTY_MESSAGE)
        @Schema(description = "Above 0, decimal text") String qty,
        @NotNull @Pattern(regexp = PurchaseReturnRules.RATE_PATTERN, message = PurchaseReturnRules.RATE_MESSAGE)
        @Schema(description = "Per unit, before GST, above 0, decimal text") String rate) {
}
