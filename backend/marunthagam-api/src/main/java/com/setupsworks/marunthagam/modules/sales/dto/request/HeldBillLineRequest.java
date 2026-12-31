package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "HeldBillLineRequest")
public record HeldBillLineRequest(
        @NotNull UUID itemId,
        @Schema(description = "A batch of this medicine at this branch") UUID batchId,
        @NotNull @Pattern(regexp = HeldBillRules.QTY_PATTERN, message = HeldBillRules.QTY_MESSAGE)
        @Schema(description = "Decimal text above 0, e.g. \"10\" or \"2.5\"") String qty,
        @Pattern(regexp = HeldBillRules.QTY_PATTERN, message = HeldBillRules.QTY_MESSAGE)
        @Schema(description = "Free quantity, decimal text; default 0") String freeQty,
        @Pattern(regexp = HeldBillRules.MONEY_PATTERN, message = HeldBillRules.MONEY_MESSAGE)
        @Schema(description = "MRP as the counter showed it; kept as sent") String mrp,
        @Pattern(regexp = HeldBillRules.MONEY_PATTERN, message = HeldBillRules.MONEY_MESSAGE)
        @Schema(description = "Rate as the counter showed it; kept as sent") String rate,
        @Pattern(regexp = HeldBillRules.PERCENT_PATTERN, message = HeldBillRules.PERCENT_MESSAGE)
        @Schema(description = "Discount percent 0 to 100; kept as sent") String discountPct) {
}
