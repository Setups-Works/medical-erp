package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One medicine and batch on a supplier's bill. Kept as entered; posting only adds the stock batch it went into. */
@Entity
@Table(name = "purchase_line")
public class PurchaseLine extends TenantScopedEntity {

    /** The prices printed on the pack or agreed for it; all but the MRP may be unknown. */
    public record Prices(BigDecimal rate, BigDecimal mrp, BigDecimal ptr, BigDecimal pts, BigDecimal sellingRate) {
    }

    /** What is taken off the rate, in percent. */
    public record Discounts(BigDecimal scheme, BigDecimal trade, BigDecimal cash, BigDecimal special) {
    }

    /** A line as typed, already checked. */
    public record Content(PurchaseItem item, String batchNo, LocalDate expiry, BigDecimal qty, BigDecimal freeQty,
            Prices prices, Discounts discounts, BigDecimal gstRate) {
    }

    /** The amounts worked out when the draft was saved: a snapshot, never recomputed. */
    public record Amounts(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal total) {
    }

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiry;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(updatable = false)
    private BigDecimal mrp;

    @Column(updatable = false)
    private BigDecimal ptr;

    @Column(updatable = false)
    private BigDecimal pts;

    @Column(name = "selling_rate", updatable = false)
    private BigDecimal sellingRate;

    @Column(name = "scheme_pct", nullable = false, updatable = false)
    private BigDecimal schemePct;

    @Column(name = "discount_pct", nullable = false, updatable = false)
    private BigDecimal discountPct;

    @Column(name = "cash_discount_pct", nullable = false, updatable = false)
    private BigDecimal cashDiscountPct;

    @Column(name = "special_discount_pct", nullable = false, updatable = false)
    private BigDecimal specialDiscountPct;

    @Column(name = "gst_rate", nullable = false, updatable = false)
    private BigDecimal gstRate;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxable;

    @Column(nullable = false, updatable = false)
    private BigDecimal cgst;

    @Column(nullable = false, updatable = false)
    private BigDecimal sgst;

    @Column(nullable = false, updatable = false)
    private BigDecimal igst;

    @Column(name = "line_total", nullable = false, updatable = false)
    private BigDecimal total;

    @Column(name = "batch_id")
    private UUID batchId;

    protected PurchaseLine() {
    }

    public PurchaseLine(UUID tenantId, UUID invoiceId, int lineNo, Content content, Amounts amounts, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.invoiceId = invoiceId;
        this.lineNo = lineNo;
        this.item = content.item();
        this.batchNo = content.batchNo();
        this.expiry = content.expiry();
        this.qty = content.qty();
        this.freeQty = content.freeQty();
        this.rate = content.prices().rate();
        this.mrp = content.prices().mrp();
        this.ptr = content.prices().ptr();
        this.pts = content.prices().pts();
        this.sellingRate = content.prices().sellingRate();
        this.schemePct = content.discounts().scheme();
        this.discountPct = content.discounts().trade();
        this.cashDiscountPct = content.discounts().cash();
        this.specialDiscountPct = content.discounts().special();
        this.gstRate = content.gstRate();
        this.taxable = amounts.taxable();
        this.cgst = amounts.cgst();
        this.sgst = amounts.sgst();
        this.igst = amounts.igst();
        this.total = amounts.total();
    }

    /** Posting put the goods into this batch of the stock. */
    public void receivedInto(UUID batch) {
        this.batchId = batch;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiry() {
        return expiry;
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

    public BigDecimal getMrp() {
        return mrp;
    }

    public BigDecimal getPtr() {
        return ptr;
    }

    public BigDecimal getPts() {
        return pts;
    }

    public BigDecimal getSellingRate() {
        return sellingRate;
    }

    public BigDecimal getSchemePct() {
        return schemePct;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public BigDecimal getCashDiscountPct() {
        return cashDiscountPct;
    }

    public BigDecimal getSpecialDiscountPct() {
        return specialDiscountPct;
    }

    public BigDecimal getGstRate() {
        return gstRate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getCgst() {
        return cgst;
    }

    public BigDecimal getSgst() {
        return sgst;
    }

    public BigDecimal getIgst() {
        return igst;
    }

    public BigDecimal getTotal() {
        return total;
    }
}
