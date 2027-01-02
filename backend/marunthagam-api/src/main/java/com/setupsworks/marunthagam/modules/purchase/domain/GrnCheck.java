package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** The check-in of one goods received note (WHS-19). Every scan raises its version. */
@Entity
@Table(name = "grn_check")
public class GrnCheck extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "receipt_id", nullable = false, updatable = false)
    private GoodsReceipt receipt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GrnCheckStatus status = GrnCheckStatus.OPEN;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by")
    private UUID completedBy;

    protected GrnCheck() {
    }

    public GrnCheck(UUID tenantId, GoodsReceipt receipt, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = receipt.getBranch().getId();
        this.receipt = receipt;
        this.startedAt = getCreatedAt();
    }

    /** A scan was added or removed. */
    public void scansChanged(UUID by, Instant now) {
        touched(by, now);
    }

    public void complete(UUID by, Instant now) {
        this.status = GrnCheckStatus.COMPLETED;
        this.completedBy = by;
        touched(by, now);
        this.completedAt = getUpdatedAt();
    }

    public boolean isOpen() {
        return status == GrnCheckStatus.OPEN;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public GoodsReceipt getReceipt() {
        return receipt;
    }

    public GrnCheckStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public UUID getCompletedBy() {
        return completedBy;
    }
}
