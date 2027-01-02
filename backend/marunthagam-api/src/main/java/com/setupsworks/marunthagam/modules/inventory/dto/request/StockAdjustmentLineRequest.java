package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** {@code qtyChange} is signed decimal text, e.g. "-3" or "12.5": up to 14 digits and 4 decimals, as the column holds. */
@Schema(name = "NewStockAdjustmentLine")
public record StockAdjustmentLineRequest(
        @NotNull UUID batchId,
        @NotNull @Pattern(regexp = "-?[0-9]{1,14}(\\.[0-9]{1,4})?",
                message = "Use a number with up to 4 decimals, like -3 or 12.5.") String qtyChange) {
}
