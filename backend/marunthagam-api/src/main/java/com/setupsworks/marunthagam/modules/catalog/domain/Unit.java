package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;

/** What stock is counted and sold in (CAT-17). The code is stored upper-case. Never deleted, only made inactive. */
@Entity
@Table(name = "unit")
public class Unit extends TenantScopedEntity {

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "allows_decimal", nullable = false)
    private boolean allowsDecimal;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The name as {@code ux_unit_tenant_name} compares it; for queries only, empty on a unit not read back yet. */
    @Formula("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))")
    private String nameKey;

    protected Unit() {
    }

    /** A new unit is active. The code is already upper-case and the name tidied. */
    public Unit(UUID tenantId, String code, String name, boolean allowsDecimal, UUID by, Instant now) {
        super(tenantId, by, now);
        this.code = code;
        this.name = name;
        this.allowsDecimal = allowsDecimal;
        this.active = true;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String code, String name, boolean allowsDecimal, boolean active, UUID by, Instant now) {
        this.code = code;
        this.name = name;
        this.allowsDecimal = allowsDecimal;
        this.active = active;
        touched(by, now);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isAllowsDecimal() {
        return allowsDecimal;
    }

    public boolean isActive() {
        return active;
    }
}
