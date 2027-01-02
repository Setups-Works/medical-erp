package com.setupsworks.marunthagam.modules.inventory.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(name = "MrpRevisionRequest")
public record MrpRevisionRequest(@NotNull UUID itemId,
        @Schema(description = "Leave out for every batch of the medicine above the new MRP") UUID batchId,
        @NotNull @Pattern(regexp = MRP, message = MESSAGE) String mrp,
        @Pattern(regexp = PRICE, message = MESSAGE) String ptr,
        @Pattern(regexp = PRICE, message = MESSAGE) String pts,
        @Schema(description = "Today when left out") LocalDate effectiveFrom,
        @NotBlank @Size(min = 3, max = 200) @Pattern(regexp = "[^\\p{Cntrl}]*") String reason) {

    /** Up to 9 digits and 2 decimals; more than zero for the MRP. */
    private static final String PRICE = "[0-9]{1,9}(\\.[0-9]{1,2})?";
    private static final String MRP = "(?!0+(\\.0+)?$)" + PRICE;
    private static final String MESSAGE = "Enter a price with up to 2 decimals.";
}
