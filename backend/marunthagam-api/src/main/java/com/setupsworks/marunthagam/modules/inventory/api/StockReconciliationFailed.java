package com.setupsworks.marunthagam.modules.inventory.api;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when the nightly stock reconciliation finds batches whose {@code stock_balance} no longer equals the sum of
 * their ledger movements ({@code driftCount > 0}). Carries ids and counts only, never quantities or names.
 * Nothing listens yet: the alerting module (notifications to the owner / inventory manager) is not built, so for now
 * the only trace is the run record on /inventory/reconciliation and the log line.
 */
public record StockReconciliationFailed(UUID tenantId, UUID runId, int driftCount, int batchesChecked,
        Instant finishedAt) {
}
