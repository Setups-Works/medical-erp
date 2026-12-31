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

/** One medicine of a held bill, as the counter had it. Never changes. */
@Entity
@Table(name = "held_bill_line")
public class HeldBillLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "held_bill_id", nullable = false, updatable = false)
    private HeldBill bill;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(name = "batch_id", updatable = false)
    private UUID batchId;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    @Column(updatable = false)
    private BigDecimal mrp;

    @Column(updatable = false)
    private BigDecimal rate;

    @Column(name = "discount_pct", updatable = false)
    private BigDecimal discountPct;

    protected HeldBillLine() {
    }

    HeldBillLine(HeldBill bill, int lineNo, HeldBill.Line line, UUID by, Instant now) {
        super(bill.getTenantId(), by, now);
        this.bill = bill;
        this.lineNo = lineNo;
        this.itemId = line.itemId();
        this.itemName = line.itemName();
        this.batchId = line.batchId();
        this.batchNo = line.batchNo();
        this.qty = line.qty();
        this.freeQty = line.freeQty();
        this.mrp = line.mrp();
        this.rate = line.rate();
        this.discountPct = line.discountPct();
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getFreeQty() {
        return freeQty;
    }

    public BigDecimal getMrp() {
        return mrp;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }
}
