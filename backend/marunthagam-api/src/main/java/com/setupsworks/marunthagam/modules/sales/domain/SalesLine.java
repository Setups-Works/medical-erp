package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One medicine of an invoice: its name, batch, price and tax as on the day. Never changes. */
@Entity
@Table(name = "sales_line")
public class SalesLine extends TenantScopedEntity {

    /** What was sold, copied from the medicine and its batch. */
    @Embeddable
    public record Goods(
            @Column(name = "item_id") UUID itemId, @Column(name = "item_name") String itemName, @Column(name = "batch_id") UUID batchId,
            @Column(name = "batch_no") String batchNo, @Column(name = "expiry_date") LocalDate expiryDate, BigDecimal mrp,
            @Column(name = "hsn_code") String hsnCode, @Column(name = "manufacturer_name") String manufacturerName,
            @Column(name = "pack_label") String packLabel, @Column(name = "schedule_code") String scheduleCode) {
    }

    /** {@code qty} in packs; {@code looseQty} is set when units were sold out of a pack. */
    @Embeddable
    public record Quantity(
            BigDecimal qty, @Column(name = "loose_qty") BigDecimal looseQty) {
    }

    /** {@code discount} holds the bill and offer discounts too. */
    @Embeddable
    public record Amounts(
            BigDecimal rate, @Column(name = "discount_pct") BigDecimal discountPct, BigDecimal discount,
            @Column(name = "bill_discount") BigDecimal billDiscount, @Column(name = "offer_discount") BigDecimal offerDiscount,
            @Column(name = "gst_rate") BigDecimal gstRate, @Column(name = "cess_rate") BigDecimal cessRate, BigDecimal taxable, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal cess, @Column(name = "line_total") BigDecimal lineTotal) {
    }

    /** Why the line is not the first choice: a batch passed over (INV-18), or another medicine asked for first (POS-23). */
    @Embeddable
    public record Switched(
            @Column(name = "fefo_override_reason") String fefoOverrideReason, @Column(name = "converted_from_item_id") UUID convertedFromItemId,
            @Column(name = "converted_from_name") String convertedFromName) {
    }

    /**
     * What only an office invoice sets. {@code replacement}: the line replaces returned goods (RET-07). {@code orderLineId}: the line of
     * the sales order it delivers, {@code orderFree} when these are that line's free goods.
     */
    @Embeddable
    public record Terms(
            @Column(name = "free_qty") BigDecimal freeQty, @Column(name = "cash_discount_pct") BigDecimal cashDiscountPct,
            @Column(name = "special_discount_pct") BigDecimal specialDiscountPct, boolean replacement,
            @Column(name = "order_line_id") UUID orderLineId, @Column(name = "order_free") boolean orderFree) {

        static final Terms NONE = new Terms(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false, null, false);
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SalesInvoice invoice;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Embedded
    private Goods goods;

    @Embedded
    private Quantity quantity;

    @Embedded
    private Amounts amounts;

    @Embedded
    private Switched switched;

    @Embedded
    private Terms terms;

    protected SalesLine() {
    }

    SalesLine(SalesInvoice invoice, UUID id, int lineNo, Goods goods, Quantity quantity, Amounts amounts, Switched switched,
            Terms terms) {
        super(id, invoice.getTenantId(), invoice.getCreatedBy(), invoice.getCreatedAt());
        this.invoice = invoice;
        this.branchId = invoice.getBranchId();
        this.lineNo = lineNo;
        this.goods = goods;
        this.quantity = quantity;
        this.amounts = amounts;
        this.switched = switched;
        this.terms = terms;
    }

    /** Null on a line that is as it was asked for. */
    public Switched getSwitched() {
        return switched;
    }

    public Terms getTerms() {
        return terms;
    }

    public SalesInvoice getInvoice() {
        return invoice;
    }

    public int getLineNo() {
        return lineNo;
    }

    public Goods getGoods() {
        return goods;
    }

    public Quantity getQuantity() {
        return quantity;
    }

    public Amounts getAmounts() {
        return amounts;
    }
}
