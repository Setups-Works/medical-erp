package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistRules;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "SubStockistSaleLineRequest")
public record SubStockistSaleLineRequest(@NotNull UUID itemId, @Size(max = SubStockistRules.BATCH_MAX) String batchNo,
        @NotNull @Pattern(regexp = SubStockistRules.QTY_PATTERN, message = SubStockistRules.QTY_MESSAGE) String qty,
        @Pattern(regexp = "^$|" + SubStockistRules.QTY_PATTERN, message = SubStockistRules.QTY_MESSAGE) String freeQty,
        @NotNull @Pattern(regexp = SubStockistRules.RATE_PATTERN, message = SubStockistRules.RATE_MESSAGE) String rate) {
}
