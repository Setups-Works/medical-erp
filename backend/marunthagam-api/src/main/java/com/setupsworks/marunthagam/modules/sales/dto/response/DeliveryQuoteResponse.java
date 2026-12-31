package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;

/** {@code zoneName} null: no delivery area has this PIN code. */
@Schema(name = "DeliveryQuote")
public record DeliveryQuoteResponse(String zoneName, @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal charge,
        @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal freeFrom) {
}
