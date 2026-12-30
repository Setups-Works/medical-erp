package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** One salt of a {@link Composition} with its strength and unit. Written once with it, never changed. */
@Embeddable
public class CompositionLine {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "salt_id", nullable = false)
    private Salt salt;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false, precision = 12, scale = 3)
    private BigDecimal strength;

    /** A code of the platform list {@code strength_unit}. */
    @Column(name = "unit_code", nullable = false)
    private String unitCode;

    protected CompositionLine() {
    }

    /** More than 3 decimals are refused, never rounded away. */
    public CompositionLine(Salt salt, BigDecimal strength, String unitCode) {
        this.salt = salt;
        this.tenantId = salt.getTenantId();
        this.strength = strength.setScale(3);
        this.unitCode = unitCode;
    }

    public Salt getSalt() {
        return salt;
    }

    public BigDecimal getStrength() {
        return strength;
    }

    public String getUnitCode() {
        return unitCode;
    }
}
