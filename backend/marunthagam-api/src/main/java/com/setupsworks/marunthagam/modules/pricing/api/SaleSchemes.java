package com.setupsworks.marunthagam.modules.pricing.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The schemes a customer gets on a day, for a module that quotes a price outside the billing screens (MKT-03). No
 * permission check: the caller checks its own.
 */
public interface SaleSchemes {

    /** Buy {@code buyQty}, get {@code freeQty} free, for whole slabs. */
    record FreeSlab(BigDecimal buyQty, BigDecimal freeQty) {

        public BigDecimal freeFor(BigDecimal billed) {
            return billed == null || billed.signum() <= 0 ? BigDecimal.ZERO
                    : billed.divide(buyQty, 0, java.math.RoundingMode.FLOOR).multiply(freeQty);
        }
    }

    record ItemDiscount(String name, BigDecimal pct) {
    }

    /** {@code offers}: the bill-value schemes in words; they are judged on the final invoice, so they are not priced here. */
    record Schemes(Map<UUID, FreeSlab> free, Map<UUID, ItemDiscount> discounts, List<String> offers) {
    }

    Schemes of(UUID tenantId, UUID partyId, Collection<UUID> itemIds, LocalDate day);
}
