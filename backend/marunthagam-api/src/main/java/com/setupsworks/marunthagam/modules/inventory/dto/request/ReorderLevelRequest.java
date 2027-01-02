package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Limits follow item_branch_setting (V202612051400); the cross-field rules are checked in the service. */
@Schema(name = "ReorderLevelRequest")
public record ReorderLevelRequest(
        @NotNull UUID branchId,
        @NotNull @Pattern(regexp = QTY, message = QTY_MESSAGE) String minQty,
        @Pattern(regexp = QTY, message = QTY_MESSAGE) String maxQty,
        @Pattern(regexp = QTY, message = QTY_MESSAGE) String reorderQty) {

    /** Non-negative decimal text: up to 14 digits and 4 decimals, as the numeric(18,4) column holds. */
    private static final String QTY = "[0-9]{1,14}(\\.[0-9]{1,4})?";
    private static final String QTY_MESSAGE = "Use a number with up to 4 decimals, like 10 or 2.5.";
}
