package com.setupsworks.marunthagam.modules.pricing.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Margin price rules and company-wise discounts for the callers that price a line (PRC-03, PRC-11). No permission check: the caller checks its own.
 * The caller supplies what pricing cannot read: the medicine's current MRP and cost (from stock) and its manufacturer (from the catalog).
 */
public interface PriceRules {

    /** The rate a rule works out for the medicine on this price list; {@code ruleId} names the rule that applied. Never above the MRP when it is known. */
    record RuleRate(UUID ruleId, String description, BigDecimal rate) {
    }

    /** The most specific active rule of the list that can be worked out with the facts given (a rule that needs the MRP or the cost is skipped when it is missing). */
    Optional<RuleRate> ruleRate(UUID tenantId, UUID priceListId, UUID itemId, UUID manufacturerId, BigDecimal mrp, BigDecimal cost);

    /** The discount percent for the manufacturer on this day: the rule for the customer's price list first, then the general one; empty when none. */
    Optional<BigDecimal> companyDiscountPct(UUID tenantId, UUID priceListId, UUID manufacturerId, LocalDate on);
}
