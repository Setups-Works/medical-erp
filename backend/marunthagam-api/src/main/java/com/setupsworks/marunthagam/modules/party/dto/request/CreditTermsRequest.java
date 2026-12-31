package com.setupsworks.marunthagam.modules.party.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** An empty {@code creditLimit} removes the limit. The configured maximums are checked by the service. */
@Schema(name = "CreditTermsRequest")
public record CreditTermsRequest(
        @Size(max = 20) @Pattern(regexp = "^$|^\\d{1,12}(\\.\\d{1,2})?$",
                message = "Enter a credit limit with up to 2 decimals, or leave it empty.") String creditLimit,
        @Min(value = 0, message = "Enter credit days from 0 to 365.") Integer creditDays,
        @Min(1) @Max(1000) Integer maxOpenBills,
        @Min(1) @Max(3660) Integer maxBillAgeDays,
        @NotBlank(message = "Give a reason of 3 to 200 characters.")
        @Size(min = 3, max = 200, message = "Give a reason of 3 to 200 characters.") String reason) {
}
