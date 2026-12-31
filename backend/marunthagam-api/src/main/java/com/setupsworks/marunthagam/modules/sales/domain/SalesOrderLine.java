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

/** One medicine of a sales order. A changed draft gets new lines. */
@Entity
@Table(name = "sales_order_line")
public class SalesOrderLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private SalesOrder order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private SaleItem item;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(name = "discount_pct", nullable = false, updatable = false)
    private BigDecimal discountPct;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected SalesOrderLine() {
    }

    SalesOrderLine(SalesOrder order, int lineNo, SalesOrder.Line line, UUID by, Instant now) {
        super(order.getTenantId(), by, now);
        this.order = order;
        this.lineNo = lineNo;
        this.item = line.item();
        this.qty = line.qty();
        this.freeQty = line.freeQty();
        this.rate = line.rate();
        this.discountPct = line.discountPct();
        this.amount = line.amount();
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

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getFreeQty() {
        return freeQty;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
