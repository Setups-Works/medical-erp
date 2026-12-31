package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The customer's own values, not the group's. */
@Schema(name = "CreditTerms")
public record CreditTermsResponse(UUID customerId, String name, String creditLimit, Integer creditDays, long version,
        Integer maxOpenBills, Integer maxBillAgeDays) {
}
