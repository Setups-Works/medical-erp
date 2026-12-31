package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A medicine's price and stock defaults (PRC-12, PRC-13, CAT-27). Percentages, lead time and warehouses are null when not
 * set; the suppliers are in rank order and kept as {@link PreferredSupplier} rows.
 */
public record ItemDefaults(BigDecimal purchaseDiscountPct, BigDecimal saleDiscountPct, BigDecimal maxDiscountPct,
        BigDecimal minMarkupPct, BigDecimal maxMarkupPct, BigDecimal commissionPct, Integer leadTimeDays,
        List<UUID> preferredSupplierIds, UUID defaultInWarehouseId, UUID defaultOutWarehouseId) {
}
