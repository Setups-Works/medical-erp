package com.setupsworks.marunthagam.modules.party.dto.request;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** {@code amount}: the value of the one bill allowed, as decimal text. */
@Schema(name = "CreditOverrideRequest")
public record CreditOverrideRequest(
        @NotBlank(message = "Enter the bill value you allow, above 0, with up to 2 decimals.") @Size(max = 20)
        @Pattern(regexp = "^\\d{1,12}(\\.\\d{1,2})?$",
                message = "Enter the bill value you allow, above 0, with up to 2 decimals.") String amount,
        @NotNull(message = "Choose a time in the future.") Instant validUntil,
        @NotBlank(message = "Give a reason of 3 to 200 characters.")
        @Size(min = 3, max = 200, message = "Give a reason of 3 to 200 characters.") String reason) {
}
