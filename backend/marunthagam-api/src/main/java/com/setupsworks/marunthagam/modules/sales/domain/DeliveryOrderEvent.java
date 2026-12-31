package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One step of a home delivery, with the rider who had it then. Never changed. */
@Entity
@Table(name = "delivery_order_event")
public class DeliveryOrderEvent {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private DeliveryOrder order;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private DeliveryStatus status;

    @Column(name = "rider_id", updatable = false)
    private UUID riderId;

    @Column(nullable = false, updatable = false)
    private Instant at;

    @Column(name = "by_user", updatable = false)
    private UUID byUser;

    protected DeliveryOrderEvent() {
    }

    /** The step the order just took. */
    DeliveryOrderEvent(DeliveryOrder order, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = order.getTenantId();
        this.order = order;
        this.status = order.getStatus();
        this.riderId = order.getRiderId();
        this.at = now;
        this.byUser = by;
    }

    public DeliveryStatus getStatus() {
        return status;
    }

    public Instant getAt() {
        return at;
    }
}
