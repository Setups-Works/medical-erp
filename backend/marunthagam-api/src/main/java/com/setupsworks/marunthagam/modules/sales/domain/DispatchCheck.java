package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** The scanning of one packed challan before it leaves (WHS-19). Completed only when everything matches, then closed for good. */
@Entity
@Table(name = "dispatch_check")
public class DispatchCheck extends TenantScopedEntity {

    public enum Status {
        OPEN, COMPLETED
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "challan_id", nullable = false, updatable = false)
    private UUID challanId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completed_by")
    private UUID completedBy;

    protected DispatchCheck() {
    }

    public DispatchCheck(UUID tenantId, UUID branchId, UUID challanId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.challanId = challanId;
        this.status = Status.OPEN;
        this.startedAt = now;
    }

    /** A scan was added or removed: whoever completes the check must have seen it. */
    public void scansChanged(UUID by, Instant now) {
        touched(by, now);
    }

    public void complete(UUID by, Instant now) {
        touched(by, now);
        this.status = Status.COMPLETED;
        this.completedAt = now;
        this.completedBy = by;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getChallanId() {
        return challanId;
    }

    public Status getStatus() {
        return status;
    }
}
