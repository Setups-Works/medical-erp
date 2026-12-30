package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;

/**
 * A medicine. Nothing changes it here yet: only what the other masters need is mapped, and {@code ItemStore} still writes the
 * table until the medicine pages move to JPA.
 */
@Entity
@BatchSize(size = 100)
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

    /** A code of the platform list {@code drug_schedule}; null until a pharmacist confirms it. */
    private String schedule;

    @Column(name = "discontinued_at")
    private LocalDate discontinuedAt;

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

    public boolean isDiscontinued() {
        return discontinuedAt != null;
    }

    public UUID getMergedIntoId() {
        return mergedIntoId;
    }
}
