package com.setupsworks.marunthagam.modules.pricing.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.domain.TradeSchemeRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A bill that isn't saved: {@code amount} is a line's value before scheme discounts and GST. */
@Schema(name = "SchemeEvaluateRequest")
public record EvaluateSchemesRequest(UUID partyId, LocalDate date,
        @NotEmpty @Size(max = 200) List<@Valid Line> lines) {

    @Schema(name = "SchemeEvaluateLine")
    public record Line(@NotNull UUID itemId,
            @NotNull @Pattern(regexp = TradeSchemeRules.AMOUNT_PATTERN,
                    message = "Enter an amount, with up to 2 decimals.") String amount) {
    }
}
