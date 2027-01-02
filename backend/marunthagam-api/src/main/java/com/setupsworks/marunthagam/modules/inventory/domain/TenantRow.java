package com.setupsworks.marunthagam.modules.inventory.domain;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** A tenant's row in a table that keeps no version: written once, or changed only under its document's lock. */
@MappedSuperclass
public abstract class TenantRow implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Transient
    private boolean fresh;

    protected TenantRow() {
    }

    protected TenantRow(UUID tenantId) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.fresh = true;
    }

    /** The key is always set, so Spring Data would otherwise look for the row before inserting it. */
    @Override
    public boolean isNew() {
        return fresh;
    }

    @PostPersist
    void saved() {
        this.fresh = false;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }
}
