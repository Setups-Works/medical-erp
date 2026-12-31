package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.SchemeUse;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow free_qty_scheme (V202612041600). */
@Schema(name = "FreeQtySchemeCreateRequest")
public record CreateFreeQtySchemeRequest(@NotNull UUID itemId, @NotNull SchemeUse appliesTo,
        @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String buyQty,
        @NotNull @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
        @NotNull LocalDate validFrom, LocalDate validTo, @Size(max = FreeQtyRules.NOTES_MAX) String notes) {
}
