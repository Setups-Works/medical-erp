package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** A slab as it is stored. The salesman is repeated so that the database allows slabs only where there is one to pay. */
@Embeddable
public class SalesTargetSlab {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "salesman_id", nullable = false, updatable = false)
    private UUID salesmanId;

    @Column(name = "from_percent", nullable = false)
    private BigDecimal fromPercent;

    @Column(nullable = false)
    private BigDecimal reward;

    protected SalesTargetSlab() {
    }

    SalesTargetSlab(UUID tenantId, UUID salesmanId, SalesTargetRules.Slab slab) {
        this.tenantId = tenantId;
        this.salesmanId = salesmanId;
        this.fromPercent = slab.fromPercent();
        this.reward = slab.reward();
    }

    SalesTargetRules.Slab slab() {
        return new SalesTargetRules.Slab(fromPercent, reward);
    }
}
