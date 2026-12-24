package com.setupsworks.marunthagam.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * The default discounts and maximum discount cap for a party (PTY-27, PRC-06). The document keeps its own copy:
 * changing the party later never changes a saved document. No permission check: the caller checks its own.
 */
public interface PartyDiscounts {

    /** Percentages 0 to 100; null = none. Discounts default from the group; caps are the stricter party/group cap. */
    record Defaults(BigDecimal discountPct, BigDecimal cashDiscountPct, BigDecimal specialDiscountPct,
            BigDecimal maxDiscountPct) {
    }

    /** Empty for a doctor, an unknown id or another tenant's id. */
    Optional<Defaults> of(UUID tenantId, UUID partyId);
}
