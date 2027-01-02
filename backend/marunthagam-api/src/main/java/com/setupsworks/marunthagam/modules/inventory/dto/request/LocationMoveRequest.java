package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code fromWarehouseId} / {@code toWarehouseId} null = stock not assigned to a warehouse. */
@Schema(name = "LocationMoveRequest")
public record LocationMoveRequest(@NotNull UUID batchId, UUID fromWarehouseId, UUID toWarehouseId,
        @NotNull @Pattern(regexp = "[0-9]{1,14}(\\.[0-9]{1,4})?", message = "Use a number above 0 with up to 4 decimals.") String qty,
        @Size(max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String note) {
}
