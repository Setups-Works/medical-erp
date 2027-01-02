package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** What is in damaged stock of a batch now: the sum of its {@link DamagedStockMovement}s. */
@Entity
@Table(name = "damaged_stock_balance")
public class DamagedStockBalance {

    @Id
    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private BigDecimal qty;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DamagedStockBalance() {
    }

    public UUID getBatchId() {
        return batchId;
    }

    public BigDecimal getQty() {
        return qty;
    }
}
