package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.DiscontinuationRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * {@code discontinuedAt} is a date (yyyy-MM-dd) not after today in India; {@code reason} is free text of 3 to 200
 * characters once trimmed, without control characters; {@code replacementItemId} is optional.
 */
@Schema(name = "DiscontinueRequest")
public record DiscontinueItemRequest(
        @NotNull(message = DiscontinuationRules.DATE_REQUIRED_MESSAGE) LocalDate discontinuedAt,
        @NotNull(message = DiscontinuationRules.REASON_MESSAGE)
        @Pattern(regexp = DiscontinuationRules.REASON, message = DiscontinuationRules.REASON_MESSAGE) String reason,
        UUID replacementItemId) {
}
