package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One scan of a medicine and batch. Never changed; it can be removed while the check is open. */
@Entity
@Table(name = "dispatch_check_scan")
public class DispatchCheckScan extends TenantScopedEntity {

    @Column(name = "check_id", nullable = false, updatable = false)
    private UUID checkId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "scanned_by", nullable = false, updatable = false)
    private UUID scannedBy;

    @Column(name = "scanned_at", nullable = false, updatable = false)
    private Instant scannedAt;

    protected DispatchCheckScan() {
    }

    public DispatchCheckScan(DispatchCheck check, UUID itemId, String batchNo, BigDecimal qty, UUID by, Instant now) {
        super(check.getTenantId(), by, now);
        this.checkId = check.getId();
        this.itemId = itemId;
        this.batchNo = batchNo;
        this.qty = qty;
        this.scannedBy = by;
        this.scannedAt = now;
    }
}
