package com.setupsworks.marunthagam.modules.party.dto.request;

import jakarta.validation.constraints.Size;

/** The whole set of values; a blank percentage clears that default. */
public record PartyDiscountsRequest(@Size(max = 6) String discountPct, @Size(max = 6) String cashDiscountPct,
        @Size(max = 6) String specialDiscountPct, @Size(max = 6) String maxDiscountPct) {
}
