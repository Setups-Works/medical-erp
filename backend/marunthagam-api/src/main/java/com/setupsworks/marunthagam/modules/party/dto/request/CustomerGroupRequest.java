package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** The whole set of values, to add or to change; blank text clears a value. Money and percent are decimal text. */
public record CustomerGroupRequest(@NotBlank(message = "Enter a name.") @Size(max = 100) String name,
        @Size(max = 10) String discountPct, @Size(max = 6) String maxDiscountPct,
        @Size(max = 20) String creditLimit, Integer creditDays,
        @NotNull Boolean active, @Size(max = 20) String groupType, UUID priceListId) {
}
