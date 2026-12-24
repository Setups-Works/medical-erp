package com.setupsworks.marunthagam.modules.inventory.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Stock leaving for a posted sales invoice; the caller owns the document transaction and audit. */
public interface StockIssues {
    record IssueLine(UUID lineId, UUID batchId, BigDecimal qty) {}

    void issue(UUID tenantId, UUID branchId, UUID invoiceId, List<IssueLine> lines, UUID userId);
}
