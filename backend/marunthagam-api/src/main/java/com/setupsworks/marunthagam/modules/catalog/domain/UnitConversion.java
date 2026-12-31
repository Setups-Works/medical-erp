package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One larger unit holds {@code factor} smaller units (CAT-17). The units never change: remove it and add another. */
@Entity
@Table(name = "unit_conversion")
public class UnitConversion extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_unit_id", nullable = false, updatable = false)
    private Unit fromUnit;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_unit_id", nullable = false, updatable = false)
    private Unit toUnit;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal factor;

    protected UnitConversion() {
    }

    public UnitConversion(UUID tenantId, Unit fromUnit, Unit toUnit, BigDecimal factor, UUID by, Instant now) {
        super(tenantId, by, now);
        this.fromUnit = fromUnit;
        this.toUnit = toUnit;
        this.factor = threeDecimals(factor);
    }

    /** Call it only for a different factor: it always raises the version. */
    public void changeFactor(BigDecimal factor, UUID by, Instant now) {
        this.factor = threeDecimals(factor);
        touched(by, now);
    }

    /** As the column keeps it. More decimals are refused, never rounded away. */
    private static BigDecimal threeDecimals(BigDecimal factor) {
        return factor.setScale(3);
    }

    public Unit getFromUnit() {
        return fromUnit;
    }

    public Unit getToUnit() {
        return toUnit;
    }

    public BigDecimal getFactor() {
        return factor;
    }
}
