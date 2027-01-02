package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One scan of a check-in: a medicine and batch, how many, and the rack they went on. */
@Entity
@Table(name = "grn_check_scan")
public class GrnCheckScan extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "check_id", nullable = false, updatable = false)
    private UUID checkId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rack_id", nullable = false, updatable = false)
    private PurchaseRack rack;

    @Column(name = "scanned_by", nullable = false, updatable = false)
    private UUID scannedBy;

    @Column(name = "scanned_at", nullable = false, updatable = false)
    private Instant scannedAt;

    protected GrnCheckScan() {
    }

    public GrnCheckScan(GrnCheck check, PurchaseItem item, String batchNo, BigDecimal qty, PurchaseRack rack, UUID by,
            Instant now) {
        super(check.getTenantId(), by, now);
        this.branchId = check.getBranchId();
        this.checkId = check.getId();
        this.item = item;
        this.batchNo = batchNo;
        this.qty = qty;
        this.rack = rack;
        this.scannedBy = by;
        this.scannedAt = getCreatedAt();
    }

    public UUID getCheckId() {
        return checkId;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public PurchaseRack getRack() {
        return rack;
    }

    public UUID getScannedBy() {
        return scannedBy;
    }

    public Instant getScannedAt() {
        return scannedAt;
    }
}
