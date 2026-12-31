package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Something the business bought to keep, and how it loses value (ACX-04). */
@Entity
@Table(name = "fixed_asset")
public class FixedAsset extends TenantScopedEntity {

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "asset_class", nullable = false, updatable = false)
    private String assetClass;

    @Column(name = "purchase_date", nullable = false, updatable = false)
    private LocalDate purchaseDate;

    @Column(name = "cost", nullable = false, updatable = false)
    private BigDecimal cost;

    @Column(name = "salvage", nullable = false, updatable = false)
    private BigDecimal salvage;

    @Column(name = "method", nullable = false, updatable = false)
    private String method;

    @Column(name = "rate_pct", nullable = false, updatable = false)
    private BigDecimal ratePct;

    @Column(name = "paid_from", nullable = false, updatable = false)
    private String paidFrom;

    protected FixedAsset() {
    }

    public FixedAsset(UUID id, UUID tenantId, String name, String assetClass, LocalDate purchaseDate, BigDecimal cost,
            BigDecimal salvage, String method, BigDecimal ratePct, String paidFrom, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.name = name;
        this.assetClass = assetClass;
        this.purchaseDate = purchaseDate;
        this.cost = cost;
        this.salvage = salvage;
        this.method = method;
        this.ratePct = ratePct;
        this.paidFrom = paidFrom;
    }

    public String getName() {
        return name;
    }

    public String getAssetClass() {
        return assetClass;
    }

    public LocalDate getPurchaseDate() {
        return purchaseDate;
    }

    public BigDecimal getCost() {
        return cost;
    }

    public BigDecimal getSalvage() {
        return salvage;
    }

    public String getMethod() {
        return method;
    }

    public BigDecimal getRatePct() {
        return ratePct;
    }

    public String getPaidFrom() {
        return paidFrom;
    }
}
