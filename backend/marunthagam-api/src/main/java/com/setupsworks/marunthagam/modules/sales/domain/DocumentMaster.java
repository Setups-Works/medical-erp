package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** What the document masters (DOC-04) share: a name and whether it may still be picked. Never deleted. */
@MappedSuperclass
public abstract class DocumentMaster extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected DocumentMaster() {
    }

    protected DocumentMaster(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    public final void write(MasterDetails d) {
        this.name = d.name();
        this.active = d.active();
        put(d);
    }

    public final void change(MasterDetails d, UUID by, Instant now) {
        touched(by, now);
        write(d);
    }

    /** The fields only this kind has. */
    protected void put(MasterDetails d) {
    }

    public MasterDetails details() {
        return new MasterDetails(null, name, null, null, null, null, null, active, null);
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
