package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "SalesOrderLineRequest")
public record SalesOrderLineRequest(
        @NotNull UUID itemId,
        @NotNull @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.QTY_MESSAGE)
        @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
        @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.FREE_MESSAGE)
        @Schema(description = "Free quantity of a scheme, decimal text; leave out for none") String freeQty,
        @NotNull @Pattern(regexp = SalesOrderRules.RATE_PATTERN, message = SalesOrderRules.RATE_MESSAGE)
        @Schema(description = "Agreed rate before GST, decimal text, e.g. \"98.5\"") String rate,
        @Pattern(regexp = SalesOrderRules.DISCOUNT_PATTERN, message = SalesOrderRules.DISCOUNT_MESSAGE)
        @Schema(description = "Line discount %, decimal text; leave out for none") String discountPct) {
}
