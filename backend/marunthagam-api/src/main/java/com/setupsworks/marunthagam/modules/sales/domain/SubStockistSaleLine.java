package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One medicine of a secondary sale. Never changed after it is written. */
@Entity
@Table(name = "sub_stockist_sale_line")
public class SubStockistSaleLine {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false, updatable = false)
    private SubStockistSale sale;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private SaleItem item;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected SubStockistSaleLine() {
    }

    SubStockistSaleLine(SubStockistSale sale, int lineNo, SubStockistSale.Line l) {
        this.id = Uuids.v7();
        this.tenantId = sale.getTenantId();
        this.sale = sale;
        this.lineNo = lineNo;
        this.item = l.item();
        this.batchNo = l.batchNo();
        this.qty = l.qty();
        this.freeQty = l.freeQty();
        this.rate = l.rate();
        this.amount = l.amount();
    }

    public UUID getItemId() {
        return item.getId();
    }

    public String getItemName() {
        return item.getName();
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

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
