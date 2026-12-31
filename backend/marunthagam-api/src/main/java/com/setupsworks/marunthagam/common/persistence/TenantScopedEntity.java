package com.setupsworks.marunthagam.common.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

import org.springframework.data.domain.Persistable;

/**
 * A tenant's own row: UUIDv7 key, {@code tenant_id}, audit columns and the optimistic lock (DATA_MODEL.md §1).
 * {@code version} is an object on purpose: null means "not saved yet". {@link #isNew} tells Spring Data so (it would ask
 * {@link #getVersion}, which never answers null): a new entity is inserted as it is, not looked for first and copied.
 */
@MappedSuperclass
public abstract class TenantScopedEntity implements Persistable<UUID> {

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

    @Override
    public boolean isNew() {
        return version == null;
    }

    @Override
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

    public UUID getUpdatedBy() {
        return updatedBy;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}
