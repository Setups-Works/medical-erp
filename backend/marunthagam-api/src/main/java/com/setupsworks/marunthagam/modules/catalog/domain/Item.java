package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Immutable;

/**
 * A medicine. Read-only for now: only what the masters and racks need is mapped, and {@code ItemStore} still writes the
 * table until the medicine pages move to JPA.
 */
@Entity
@Immutable
@Table(name = "item")
public class Item extends TenantScopedEntity {

    private String code;

    @Column(nullable = false)
    private String name;

    /** The medicine's brand text, normalised like {@link Brand}'s name (medicines are not linked to brands yet). */
    @Formula("lower(regexp_replace(btrim(brand), '\\s+', ' ', 'g'))")
    private String brandKey;

    @Column(name = "manufacturer_id")
    private UUID manufacturerId;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Set when this medicine was merged into another: it is then inactive and only kept for history. */
    @Column(name = "merged_into_id")
    private UUID mergedIntoId;

    protected Item() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }
}
