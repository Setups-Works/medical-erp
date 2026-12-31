package com.setupsworks.marunthagam.common.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

/**
 * A tenant's own row: UUIDv7 key, {@code tenant_id}, audit columns and the optimistic lock (DATA_MODEL.md §1).
 * {@code version} is an object on purpose: null means "not saved yet", so Spring Data inserts a new entity straight away
 * instead of looking for it first (the key is always set).
 */
@MappedSuperclass
public abstract class TenantScopedEntity {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(nullable = false)
    private Long version;

    /** For Hibernate. */
    protected TenantScopedEntity() {
    }

    protected TenantScopedEntity(UUID tenantId, UUID by, Instant now) {
        this(Uuids.v7(), tenantId, by, now);
    }

    /** For a row whose id was handed out before it is saved. */
    protected TenantScopedEntity(UUID id, UUID tenantId, UUID by, Instant now) {
        this.id = id;
        this.tenantId = tenantId;
        this.createdAt = stored(now);
        this.createdBy = by;
        this.updatedAt = createdAt;
        this.updatedBy = by;
    }

    /** Call only for a real change: it makes the row dirty, which raises the version. */
    protected void touched(UUID by, Instant now) {
        this.updatedAt = stored(now);
        this.updatedBy = by;
    }

    /** PostgreSQL keeps microseconds: the answer to a save then shows the same time as the next read. */
    private static Instant stored(Instant now) {
        return now.truncatedTo(ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}
