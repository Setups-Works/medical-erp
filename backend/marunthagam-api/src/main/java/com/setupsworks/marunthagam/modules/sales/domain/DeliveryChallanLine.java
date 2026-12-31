package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;

/** One medicine of a delivery challan, from one line of its order. Never changes. */
@Entity
@Table(name = "delivery_challan_line")
@BatchSize(size = 50)
public class DeliveryChallanLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "challan_id", nullable = false, updatable = false)
    private DeliveryChallan challan;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private SaleItem item;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "order_line_id", nullable = false, updatable = false)
    private UUID orderLineId;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    protected DeliveryChallanLine() {
    }

    DeliveryChallanLine(DeliveryChallan challan, int lineNo, DeliveryChallan.Line line, UUID by, Instant now) {
        super(challan.getTenantId(), by, now);
        this.challan = challan;
        this.lineNo = lineNo;
        this.orderLineId = line.orderLineId();
        this.item = line.item();
        this.qty = line.qty();
        this.freeQty = line.freeQty();
    }

    /** Paid and free together: what is really in the parcels. */
    public BigDecimal getPieces() {
        return qty.add(freeQty);
    }

    public UUID getItemId() {
        return item.getId();
    }

    public String getItemCode() {
        return item.getCode();
    }

    public String getItemName() {
        return item.getName();
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getOrderLineId() {
        return orderLineId;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getFreeQty() {
        return freeQty;
    }
}
