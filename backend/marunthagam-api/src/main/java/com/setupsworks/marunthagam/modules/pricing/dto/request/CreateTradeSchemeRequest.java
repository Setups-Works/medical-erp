package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.FreeQtyRules;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeKind;
import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Limits follow trade_scheme (V202612183400). */
@Schema(name = "TradeSchemeCreateRequest")
public record CreateTradeSchemeRequest(@NotBlank @Size(max = TradeSchemeRules.NAME_MAX) String name,
        @NotNull TradeSchemeKind kind, UUID itemId, UUID partyId,
        @Pattern(regexp = TradeSchemeRules.AMOUNT_PATTERN, message = TradeSchemeRules.AMOUNT_MESSAGE) String minSpend,
        @Pattern(regexp = TradeSchemeRules.PCT_PATTERN, message = TradeSchemeRules.PCT_MESSAGE) String discountPct,
        UUID freeItemId,
        @Pattern(regexp = FreeQtyRules.QTY_PATTERN, message = FreeQtyRules.QTY_MESSAGE) String freeQty,
        @NotNull LocalDate validFrom, LocalDate validTo,
        @Size(max = TradeSchemeRules.NOTES_MAX) String notes) {
}
