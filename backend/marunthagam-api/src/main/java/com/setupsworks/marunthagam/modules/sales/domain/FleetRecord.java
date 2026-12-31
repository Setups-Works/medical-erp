package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** A rider, vehicle, shift or delivery area of one branch (DLV-03). Never deleted, only switched off. */
@MappedSuperclass
public abstract class FleetRecord extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected FleetRecord() {
    }

    protected FleetRecord(UUID tenantId, UUID branchId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.active = true;
    }

    /** The name and whether it is in use; the rest is set by the kind of record. */
    public void rename(String name, boolean active, UUID by, Instant now) {
        touched(by, now);
        this.name = name;
        this.active = active;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
