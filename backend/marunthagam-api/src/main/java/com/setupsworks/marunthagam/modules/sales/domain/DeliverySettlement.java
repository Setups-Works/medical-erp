package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.springframework.data.domain.Persistable;

/** All the cash a rider held, handed over at once. Written once, never changed. */
@Entity
@Table(name = "delivery_settlement")
public class DeliverySettlement implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "rider_id", nullable = false, updatable = false)
    private UUID riderId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    protected DeliverySettlement() {
    }

    public DeliverySettlement(DeliveryRider rider, BigDecimal amount, UUID key, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = rider.getTenantId();
        this.branchId = rider.getBranchId();
        this.riderId = rider.getId();
        this.amount = amount;
        this.idempotencyKey = key;
        this.createdAt = now;
        this.createdBy = by;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** It is only ever saved when it is made. */
    @Override
    public boolean isNew() {
        return true;
    }
}
