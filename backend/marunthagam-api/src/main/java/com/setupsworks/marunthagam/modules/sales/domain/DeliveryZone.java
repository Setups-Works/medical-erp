package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A delivery area and its charge. {@code freeFrom}: from this bill amount delivery is free, null never. */
@Entity
@Table(name = "delivery_zone")
public class DeliveryZone extends FleetRecord {

    @Column(nullable = false)
    private BigDecimal charge;

    @Column(name = "free_from")
    private BigDecimal freeFrom;

    protected DeliveryZone() {
    }

    public DeliveryZone(UUID tenantId, UUID branchId, UUID by, Instant now) {
        super(tenantId, branchId, by, now);
    }

    public void set(BigDecimal charge, BigDecimal freeFrom) {
        this.charge = charge;
        this.freeFrom = freeFrom;
    }

    public BigDecimal getCharge() {
        return charge;
    }

    public BigDecimal getFreeFrom() {
        return freeFrom;
    }
}
