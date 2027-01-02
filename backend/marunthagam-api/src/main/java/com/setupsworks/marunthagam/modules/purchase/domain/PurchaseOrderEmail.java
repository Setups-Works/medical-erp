package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.springframework.data.domain.Persistable;

/** One attempt to email an order to its supplier. Rows are only ever added. */
@Entity
@Table(name = "purchase_order_email")
public class PurchaseOrderEmail implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "sent_to", nullable = false, updatable = false)
    private String sentTo;

    @Column(nullable = false, updatable = false)
    private String status;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    @Column(name = "sent_by", updatable = false)
    private UUID sentBy;

    protected PurchaseOrderEmail() {
    }

    public PurchaseOrderEmail(UUID tenantId, UUID orderId, String sentTo, boolean sent, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.orderId = orderId;
        this.sentTo = sentTo;
        this.status = sent ? "SENT" : "FAILED";
        this.sentAt = now;
        this.sentBy = by;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return true;
    }
}
