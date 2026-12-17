package com.setupsworks.meno.modules.party.api;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * The default discounts a new sale or purchase document copies for its party (PTY-27). The document keeps its own copy:
 * changing the party later never changes a saved document. No permission check: the caller checks its own.
 */
public interface PartyDiscounts {

    /** Percentages 0 to 100; null = none. {@code discountPct} falls back to the customer group's discount. */
    record Defaults(BigDecimal discountPct, BigDecimal cashDiscountPct, BigDecimal specialDiscountPct) {
    }

    /** Empty for a doctor, an unknown id or another tenant's id. */
    Optional<Defaults> of(UUID tenantId, UUID partyId);
}
