package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One year's depreciation of an asset, in the books. */
@Entity
@Table(name = "fixed_asset_depreciation")
public class AssetDepreciation extends TenantScopedEntity {

    @Column(name = "asset_id", nullable = false, updatable = false)
    private UUID assetId;

    @Column(name = "fy_year", nullable = false, updatable = false)
    private int year;

    @Column(name = "amount", nullable = false, updatable = false)
    private BigDecimal amount;

    protected AssetDepreciation() {
    }

    public AssetDepreciation(UUID tenantId, UUID assetId, int year, BigDecimal amount, UUID by, Instant now) {
        super(tenantId, by, now);
        this.assetId = assetId;
        this.year = year;
        this.amount = amount;
    }

    public UUID getAssetId() {
        return assetId;
    }

    public int getYear() {
        return year;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
