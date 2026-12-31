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

/** One medicine of a quotation, as priced that day. Never changed. */
@Entity
@Table(name = "quotation_line")
public class QuotationLine {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quotation_id", nullable = false, updatable = false)
    private Quotation quotation;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(name = "pack_label", updatable = false)
    private String packLabel;

    @Column(name = "hsn_code", updatable = false)
    private String hsnCode;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "loose_qty", nullable = false, updatable = false)
    private BigDecimal looseQty;

    @Column(nullable = false, updatable = false)
    private BigDecimal mrp;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(name = "discount_pct", nullable = false, updatable = false)
    private BigDecimal discountPct;

    @Column(name = "gst_rate", nullable = false, updatable = false)
    private BigDecimal gstRate;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxable;

    @Column(nullable = false, updatable = false)
    private BigDecimal tax;

    @Column(nullable = false, updatable = false)
    private BigDecimal total;

    protected QuotationLine() {
    }

    QuotationLine(Quotation quotation, int lineNo, Quotation.Line line) {
        this.id = Uuids.v7();
        this.tenantId = quotation.getTenantId();
        this.quotation = quotation;
        this.lineNo = lineNo;
        this.itemId = line.itemId();
        this.itemName = line.itemName();
        this.packLabel = line.packLabel();
        this.hsnCode = line.hsnCode();
        this.qty = line.qty();
        this.looseQty = line.looseQty();
        this.mrp = line.mrp();
        this.rate = line.rate();
        this.discountPct = line.discountPct();
        this.gstRate = line.gstRate();
        this.taxable = line.taxable();
        this.tax = line.tax();
        this.total = line.total();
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

    public String getPackLabel() {
        return packLabel;
    }

    public String getHsnCode() {
        return hsnCode;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getLooseQty() {
        return looseQty;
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

    public BigDecimal getGstRate() {
        return gstRate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getTax() {
        return tax;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
