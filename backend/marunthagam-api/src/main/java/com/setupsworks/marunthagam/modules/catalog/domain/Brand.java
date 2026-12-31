package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;

/**
 * A commercial name (Dolo 650) with the company that makes it and the company that sells it, both optional and both rows
 * of the manufacturer master (CAT-16). Never deleted, only made inactive.
 */
@Entity
@Table(name = "brand")
public class Brand extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "manufacturer_id")
    private UUID manufacturerId;

    @Column(name = "marketer_id")
    private UUID marketerId;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** The name as {@code ux_brand_tenant_name} compares it; for queries only, empty on a brand not read back yet. */
    @Formula("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))")
    private String nameKey;

    protected Brand() {
    }

    /** A new brand is active. {@code name} is already tidied. */
    public Brand(UUID tenantId, String name, UUID manufacturerId, UUID marketerId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.name = name;
        this.manufacturerId = manufacturerId;
        this.marketerId = marketerId;
        this.active = true;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String name, UUID manufacturerId, UUID marketerId, boolean active, UUID by, Instant now) {
        this.name = name;
        this.manufacturerId = manufacturerId;
        this.marketerId = marketerId;
        this.active = active;
        touched(by, now);
    }

    public String getName() {
        return name;
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public UUID getMarketerId() {
        return marketerId;
    }

    public boolean isActive() {
        return active;
    }
}
