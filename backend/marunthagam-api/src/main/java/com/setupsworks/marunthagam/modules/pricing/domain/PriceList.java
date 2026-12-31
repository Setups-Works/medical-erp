package com.setupsworks.marunthagam.modules.pricing.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A named list of selling rates before GST (PRC-02). Never deleted, only switched off. */
@Entity
@Table(name = "price_list")
public class PriceList extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected PriceList() {
    }

    public PriceList(UUID tenantId, String name, UUID by, Instant now) {
        super(tenantId, by, now);
        this.name = name;
        this.active = true;
    }

    /** It always raises the version. */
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
