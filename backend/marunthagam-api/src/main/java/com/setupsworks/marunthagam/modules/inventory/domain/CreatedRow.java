package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** A {@link TenantRow} that says who wrote it and when. */
@MappedSuperclass
public abstract class CreatedRow extends TenantRow {

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    protected CreatedRow() {
    }

    protected CreatedRow(UUID tenantId, UUID by, Instant now) {
        super(tenantId);
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
