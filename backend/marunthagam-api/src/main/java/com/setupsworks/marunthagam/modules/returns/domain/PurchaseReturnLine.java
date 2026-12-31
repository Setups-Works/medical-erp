package com.setupsworks.marunthagam.modules.returns.domain;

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

/** One batch of a purchase return. Its GST is only known when the return is posted. */
@Entity
@Table(name = "purchase_return_line")
public class PurchaseReturnLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_id", nullable = false, updatable = false)
    private PurchaseReturn purchaseReturn;

    /** The branch of the return, which the database checks against the batch. */
    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private ReturnItem item;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "batch_id", nullable = false, updatable = false)
    private ReturnBatch batch;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxable;

    @Column(name = "gst_rate", nullable = false)
    private BigDecimal gstRate = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal cgst = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal sgst = BigDecimal.ZERO;

    @Column(nullable = false)
    private BigDecimal igst = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false)
    private BigDecimal lineTotal;

    protected PurchaseReturnLine() {
    }

    PurchaseReturnLine(PurchaseReturn purchaseReturn, int lineNo, PurchaseReturn.LineContent content, UUID by,
            Instant now) {
        super(purchaseReturn.getTenantId(), by, now);
        this.purchaseReturn = purchaseReturn;
        this.branchId = purchaseReturn.getPlace().getId();
        this.lineNo = lineNo;
        this.item = content.item();
        this.batch = content.batch();
        this.qty = content.qty();
        this.rate = content.rate();
        this.taxable = content.amount();
        this.lineTotal = content.amount();
    }

    /** The GST the supplier billed for this batch. */
    public void tax(BigDecimal billedRate, BigDecimal central, BigDecimal state, BigDecimal integrated, UUID by,
            Instant now) {
        touched(by, now);
        this.gstRate = billedRate;
        this.cgst = central;
        this.sgst = state;
        this.igst = integrated;
        this.lineTotal = taxable.add(central).add(state).add(integrated);
    }

    public int getLineNo() {
        return lineNo;
    }

    public ReturnItem getItem() {
        return item;
    }

    public ReturnBatch getBatch() {
        return batch;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getGstRate() {
        return gstRate;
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

    public BigDecimal getLineTotal() {
        return lineTotal;
    }
}
