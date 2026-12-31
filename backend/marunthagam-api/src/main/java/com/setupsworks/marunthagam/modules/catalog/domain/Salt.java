package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;

/** One active ingredient by name (CAT-15). Never deleted, only made inactive. */
@Entity
@BatchSize(size = 100)
@Table(name = "salt")
public class Salt extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The name as {@code ux_salt_tenant_name} compares it; for queries only, empty on a salt not read back yet. */
    @Formula("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))")
    private String nameKey;

    protected Salt() {
    }

    /** A new salt is active. The name is already tidied. */
    public Salt(UUID tenantId, String name, UUID by, Instant now) {
        super(tenantId, by, now);
        this.name = name;
        this.active = true;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String name, boolean active, UUID by, Instant now) {
        this.name = name;
        this.active = active;
        touched(by, now);
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
