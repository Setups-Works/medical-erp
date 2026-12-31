package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.springframework.data.domain.Persistable;

/** A customer's private link to one order (DLV-02). Only the hash of its token is kept. */
@Entity
@Table(name = "delivery_tracking_link")
public class DeliveryTrackingLink implements Persistable<String> {

    @Id
    @Column(name = "token_hash")
    private String tokenHash;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    protected DeliveryTrackingLink() {
    }

    public DeliveryTrackingLink(String tokenHash, DeliveryOrder order, UUID by, Instant now, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.tenantId = order.getTenantId();
        this.orderId = order.getId();
        this.createdAt = now;
        this.createdBy = by;
        this.expiresAt = expiresAt;
    }

    @Override
    public String getId() {
        return tokenHash;
    }

    /** It is only ever saved when it is made. */
    @Override
    public boolean isNew() {
        return true;
    }
}
