package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

@Schema(name = "DeliveryChallanLineRequest")
public record DeliveryChallanLineRequest(
        @NotNull UUID orderLineId,
        @NotNull @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.QTY_MESSAGE)
        @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
        @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.FREE_MESSAGE)
        @Schema(description = "Free quantity, decimal text; leave out for none") String freeQty) {
}
