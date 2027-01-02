package com.setupsworks.marunthagam.modules.inventory.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "DamagedMoveRequest")
public record DamagedMoveRequest(@NotNull @Pattern(regexp = "PUT_BACK|THROWN_AWAY") @Schema(description = "PUT_BACK or THROWN_AWAY") String action,
        @NotNull @Pattern(regexp = "(?!0+(\\.0+)?$)[0-9]{1,9}(\\.[0-9]{1,3})?", message = "Enter a quantity above zero, up to 3 decimals.") String qty,
        @NotBlank @Size(min = 3, max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String note) {
}
