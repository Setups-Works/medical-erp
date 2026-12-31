package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code openingSide}: DR = they owe us, CR = we owe them. Both null when there is no opening balance. The discounts are
 * the party's own (null = not set); {@code groupDiscountPct} is what the customer group would give instead. Credit
 * (customers and retailers only; all null for a supplier): {@code creditLimit} / {@code creditDays} are the customer's own
 * stored values, {@code effectiveCreditLimit} / {@code effectiveCreditDays} what applies (own, else the group's, null =
 * none) and {@code creditTermsSource} is OWN, GROUP (either value comes from the group) or NONE.
 */
@Schema(name = "PartyTerms")
public record PartyTermsResponse(UUID partyId, String groupId, String groupName, String openingBalance,
        String openingSide, long version, String discountPct, String cashDiscountPct, String specialDiscountPct,
        String maxDiscountPct, String groupDiscountPct, String groupMaxDiscountPct, String creditLimit,
        Integer creditDays, String effectiveCreditLimit, Integer effectiveCreditDays, String creditTermsSource) {
}
