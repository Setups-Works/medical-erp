package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One medicine on a purchase order. Changing a draft order writes its lines anew. */
@Entity
@Table(name = "purchase_order_line")
public class PurchaseOrderLine extends TenantScopedEntity {

    /** A line as typed, every value already parsed and checked, the amount worked out. */
    public record Content(UUID itemId, BigDecimal qty, BigDecimal rate, BigDecimal amount) {
    }

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected PurchaseOrderLine() {
    }

    public PurchaseOrderLine(UUID tenantId, UUID orderId, int lineNo, Content content, UUID by, Instant now) {
        super(tenantId, by, now);
        this.orderId = orderId;
        this.lineNo = lineNo;
        this.itemId = content.itemId();
        this.qty = content.qty();
        this.rate = content.rate();
        this.amount = content.amount();
    }

    public UUID getOrderId() {
        return orderId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getItemId() {
        return itemId;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
