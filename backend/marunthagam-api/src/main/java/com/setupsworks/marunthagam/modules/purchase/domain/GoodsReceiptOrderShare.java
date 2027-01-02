package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** How much of a received line counts against an order line (PUR-19). */
@Entity
@Table(name = "goods_receipt_order_alloc")
public class GoodsReceiptOrderShare extends TenantScopedEntity {

    @Column(name = "receipt_id", nullable = false, updatable = false)
    private UUID receiptId;

    @Column(name = "receipt_line_id", nullable = false, updatable = false)
    private UUID receiptLineId;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    protected GoodsReceiptOrderShare() {
    }

    public GoodsReceiptOrderShare(UUID tenantId, UUID receiptId, UUID receiptLineId, UUID orderId, UUID orderLineId,
            BigDecimal qty, UUID by, Instant now) {
        super(tenantId, by, now);
        this.receiptId = receiptId;
        this.receiptLineId = receiptLineId;
        this.orderId = orderId;
        this.orderLineId = orderLineId;
        this.qty = qty;
    }

    public UUID getReceiptId() {
        return receiptId;
    }

    public UUID getReceiptLineId() {
        return receiptLineId;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public BigDecimal getQty() {
        return qty;
    }
}
