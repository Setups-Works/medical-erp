package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A counter bill that was refused for want of stock (RPT-18). Never changes. */
@Entity
@Table(name = "sales_refused_bill")
public class RefusedBill extends TenantScopedEntity {

    @Column(name = "branch_id", updatable = false)
    private UUID branchId;

    @Column(name = "refused_by", updatable = false)
    private UUID refusedBy;

    @Column(name = "refused_at", nullable = false, updatable = false)
    private Instant refusedAt;

    @Column(name = "reason_code", nullable = false, updatable = false)
    private String reasonCode;

    @Column(nullable = false, updatable = false)
    private String message;

    protected RefusedBill() {
    }

    public RefusedBill(UUID tenantId, UUID branchId, String reasonCode, String message, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.refusedBy = by;
        this.refusedAt = now;
        this.reasonCode = reasonCode;
        this.message = message;
    }
}
