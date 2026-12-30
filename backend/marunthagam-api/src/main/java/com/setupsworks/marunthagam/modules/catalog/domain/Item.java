package com.setupsworks.marunthagam.modules.catalog.domain;

import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;
import org.hibernate.annotations.Immutable;

/**
 * A medicine. Read-only for now: only what counting a brand's or company's medicines needs is mapped, and {@code ItemStore} still
 * writes the table until the medicine pages move to JPA.
 */
@Entity
@Immutable
@Table(name = "item")
public class Item extends TenantScopedEntity {

    /** The medicine's brand text, normalised like {@link Brand}'s name (medicines are not linked to brands yet). */
    @Formula("lower(regexp_replace(btrim(brand), '\\s+', ' ', 'g'))")
    private String brandKey;

    @Column(name = "manufacturer_id")
    private UUID manufacturerId;

    protected Item() {
    }
}
