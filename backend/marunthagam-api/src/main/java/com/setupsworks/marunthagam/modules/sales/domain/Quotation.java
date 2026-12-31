package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.Formula;

/** A priced offer (POS-19): a snapshot of what the counter would bill. Never edited; it is cancelled or becomes a bill. */
@Entity
@Table(name = "quotation")
public class Quotation extends TenantScopedEntity {

    /** Expired is not stored: it is an open quotation past its date. */
    public enum Status {
        OPEN, CONVERTED, CANCELLED
    }

    public record Number(SaleBranch branch, UUID fyId, String docNo, LocalDate docDate, UUID idempotencyKey) {
    }

    /** Priced and taxed by the counter bill's engine. */
    public record Content(LocalDate validUntil, UUID partyId, String customerName, String notes, BigDecimal billDiscountPct,
            Totals totals, List<Line> lines) {
    }

    public record Totals(BigDecimal subtotal, BigDecimal discount, BigDecimal taxable, BigDecimal tax, BigDecimal roundOff,
            BigDecimal grandTotal) {
    }

    public record Line(UUID itemId, String itemName, String packLabel, String hsnCode, BigDecimal qty, BigDecimal looseQty,
            BigDecimal mrp, BigDecimal rate, BigDecimal discountPct, BigDecimal gstRate, BigDecimal taxable, BigDecimal tax,
            BigDecimal total) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private SaleBranch branch;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "valid_until", nullable = false, updatable = false)
    private LocalDate validUntil;

    @Column(name = "party_id", updatable = false)
    private UUID partyId;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(updatable = false)
    private String notes;

    @Column(name = "bill_discount_pct", nullable = false, updatable = false)
    private BigDecimal billDiscountPct;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false, updatable = false)
    private BigDecimal subtotal;

    @Column(nullable = false, updatable = false)
    private BigDecimal discount;

    @Column(nullable = false, updatable = false)
    private BigDecimal taxable;

    @Column(nullable = false, updatable = false)
    private BigDecimal tax;

    @Column(name = "round_off", nullable = false, updatable = false)
    private BigDecimal roundOff;

    @Column(name = "grand_total", nullable = false, updatable = false)
    private BigDecimal grandTotal;

    @Column(name = "converted_invoice_id")
    private UUID convertedInvoiceId;

    @Column(name = "converted_doc_no")
    private String convertedDocNo;

    @Column(name = "converted_at")
    private Instant convertedAt;

    @Column(name = "converted_by")
    private UUID convertedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @OneToMany(mappedBy = "quotation", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<QuotationLine> lines = new ArrayList<>();

    /** For lists, so they don't read every line. */
    @Formula("(select count(*) from quotation_line l where l.quotation_id = id and l.tenant_id = tenant_id)")
    private int lineCount;

    protected Quotation() {
    }

    public Quotation(UUID tenantId, Number number, Content c, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branch = number.branch();
        this.fyId = number.fyId();
        this.docNo = number.docNo();
        this.docDate = number.docDate();
        this.idempotencyKey = number.idempotencyKey();
        this.validUntil = c.validUntil();
        this.partyId = c.partyId();
        this.customerName = c.customerName();
        this.notes = c.notes();
        this.billDiscountPct = c.billDiscountPct();
        this.status = Status.OPEN;
        this.subtotal = c.totals().subtotal();
        this.discount = c.totals().discount();
        this.taxable = c.totals().taxable();
        this.tax = c.totals().tax();
        this.roundOff = c.totals().roundOff();
        this.grandTotal = c.totals().grandTotal();
        c.lines().forEach(line -> lines.add(new QuotationLine(this, lines.size() + 1, line)));
    }

    public void convert(UUID invoiceId, String invoiceNo, UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CONVERTED;
        this.convertedInvoiceId = invoiceId;
        this.convertedDocNo = invoiceNo;
        this.convertedAt = now;
        this.convertedBy = by;
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
        this.cancelledBy = by;
    }

    public boolean expired(LocalDate day) {
        return status == Status.OPEN && validUntil.isBefore(day);
    }

    public UUID getBranchId() {
        return branch.getId();
    }

    public String getBranchName() {
        return branch.getName();
    }

    public List<QuotationLine> getLines() {
        return lines;
    }

    public int getLineCount() {
        return lineCount;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getNotes() {
        return notes;
    }

    public BigDecimal getBillDiscountPct() {
        return billDiscountPct;
    }

    public Status getStatus() {
        return status;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscount() {
        return discount;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getTax() {
        return tax;
    }

    public BigDecimal getRoundOff() {
        return roundOff;
    }

    public BigDecimal getGrandTotal() {
        return grandTotal;
    }

    public UUID getConvertedInvoiceId() {
        return convertedInvoiceId;
    }

    public String getConvertedDocNo() {
        return convertedDocNo;
    }

    public Instant getConvertedAt() {
        return convertedAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
