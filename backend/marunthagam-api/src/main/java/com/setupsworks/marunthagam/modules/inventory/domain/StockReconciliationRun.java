package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One recorded check of the ledger against the balances (INV-12). Written once, never changed. */
@Entity
@Table(name = "stock_reconciliation_run")
public class StockReconciliationRun extends TenantScopedEntity {

    @Column(name = "trigger_kind", nullable = false, updatable = false)
    private String trigger;

    @Column(name = "status", nullable = false, updatable = false)
    private String status;

    @Column(name = "batches_checked", nullable = false, updatable = false)
    private int batchesChecked;

    @Column(name = "drift_count", nullable = false, updatable = false)
    private int driftCount;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "finished_at", nullable = false, updatable = false)
    private Instant finishedAt;

    @Column(name = "requested_by", updatable = false)
    private UUID requestedBy;

    protected StockReconciliationRun() {
    }

    public StockReconciliationRun(UUID tenantId, String trigger, String status, int batchesChecked, int driftCount,
            Instant startedAt, Instant finishedAt, UUID requestedBy, UUID by, Instant now) {
        super(tenantId, by, now);
        this.trigger = trigger;
        this.status = status;
        this.batchesChecked = batchesChecked;
        this.driftCount = driftCount;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.requestedBy = requestedBy;
    }

    public String getTrigger() {
        return trigger;
    }

    public String getStatus() {
        return status;
    }

    public int getBatchesChecked() {
        return batchesChecked;
    }

    public int getDriftCount() {
        return driftCount;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }
}
