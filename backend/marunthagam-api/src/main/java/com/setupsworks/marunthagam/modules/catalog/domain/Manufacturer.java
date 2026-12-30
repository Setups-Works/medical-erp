package com.setupsworks.marunthagam.modules.catalog.domain;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/**
 * A company that makes or sells medicines. Read-only for now: only what the Brand page needs is mapped, and
 * {@code ManufacturerStore} still writes the table until the Manufacturer page moves to JPA.
 */
@Entity
@Immutable
@Table(name = "manufacturer")
public class Manufacturer extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Manufacturer() {
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
