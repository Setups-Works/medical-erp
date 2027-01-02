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

/**
 * A supplier's bill in the books. DRAFT, then POSTED into stock, then perhaps REVERSED; a posted invoice keeps its
 * lines, date and amounts for good.
 */
@Entity
@Table(name = "purchase_invoice")
public class PurchaseInvoice extends TenantScopedEntity {

    /** The amounts worked out when the draft was saved: a snapshot, never recomputed. */
    public record Amounts(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal discount,
            BigDecimal freight, BigDecimal otherCharges, BigDecimal roundOff, BigDecimal grand) {
    }

    /** Our number and the supplier's. */
    public record Numbers(UUID fyId, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private PurchaseBranch branch;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private PurchaseSupplier supplier;

    @Column(name = "supplier_invoice_no", nullable = false, updatable = false)
    private String supplierInvoiceNo;

    @Column(name = "supplier_invoice_date", nullable = false, updatable = false)
    private LocalDate supplierInvoiceDate;

    @Column(nullable = false)
    private String status = PurchaseInvoiceStatus.DRAFT.name();

    @Column(updatable = false)
    private String notes;

    @Column(name = "taxable_total", nullable = false, updatable = false)
    private BigDecimal taxableTotal;

    @Column(name = "cgst_total", nullable = false, updatable = false)
    private BigDecimal cgstTotal;

    @Column(name = "sgst_total", nullable = false, updatable = false)
    private BigDecimal sgstTotal;

    @Column(name = "igst_total", nullable = false, updatable = false)
    private BigDecimal igstTotal;

    @Column(name = "cess_total", nullable = false, updatable = false)
    private BigDecimal cessTotal = BigDecimal.ZERO;

    @Column(name = "discount_total", nullable = false, updatable = false)
    private BigDecimal discountTotal;

    @Column(name = "freight_charge", nullable = false, updatable = false)
    private BigDecimal freight;

    @Column(name = "other_charges", nullable = false, updatable = false)
    private BigDecimal otherCharges;

    @Column(name = "round_off", nullable = false, updatable = false)
    private BigDecimal roundOff;

    @Column(name = "grand_total", nullable = false, updatable = false)
    private BigDecimal grandTotal;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    /** Insert leaves it to the database default; posting decides it. */
    @Column(name = "input_credit", insertable = false)
    private Boolean inputCredit;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reverse_reason")
    private String reverseReason;

    protected PurchaseInvoice() {
    }

    public PurchaseInvoice(UUID id, UUID tenantId, PurchaseBranch branch, PurchaseSupplier supplier, Numbers numbers,
            String notes, Amounts amounts, UUID idempotencyKey, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.branch = branch;
        this.supplier = supplier;
        this.fyId = numbers.fyId();
        this.docNo = numbers.docNo();
        this.docDate = numbers.docDate();
        this.supplierInvoiceNo = numbers.supplierInvoiceNo();
        this.supplierInvoiceDate = numbers.supplierInvoiceDate();
        this.notes = notes;
        this.taxableTotal = amounts.taxable();
        this.cgstTotal = amounts.cgst();
        this.sgstTotal = amounts.sgst();
        this.igstTotal = amounts.igst();
        this.discountTotal = amounts.discount();
        this.freight = amounts.freight();
        this.otherCharges = amounts.otherCharges();
        this.roundOff = amounts.roundOff();
        this.grandTotal = amounts.grand();
        this.idempotencyKey = idempotencyKey;
    }

    public void post(boolean credit, UUID by, Instant now) {
        this.status = PurchaseInvoiceStatus.POSTED.name();
        this.inputCredit = credit;
        touched(by, now);
        this.postedAt = getUpdatedAt();
    }

    public void reverse(String reason, UUID by, Instant now) {
        this.status = PurchaseInvoiceStatus.REVERSED.name();
        this.reverseReason = reason;
        touched(by, now);
        this.reversedAt = getUpdatedAt();
    }

    public BigDecimal getTaxTotal() {
        return cgstTotal.add(sgstTotal).add(igstTotal).add(cessTotal);
    }

    public PurchaseBranch getBranch() {
        return branch;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public PurchaseSupplier getSupplier() {
        return supplier;
    }

    public String getSupplierInvoiceNo() {
        return supplierInvoiceNo;
    }

    public LocalDate getSupplierInvoiceDate() {
        return supplierInvoiceDate;
    }

    public String getStatus() {
        return status;
    }

    public String getNotes() {
        return notes;
    }

    public BigDecimal getTaxableTotal() {
        return taxableTotal;
    }

    public BigDecimal getCgstTotal() {
        return cgstTotal;
    }

    public BigDecimal getSgstTotal() {
        return sgstTotal;
    }

    public BigDecimal getIgstTotal() {
        return igstTotal;
    }

    public BigDecimal getDiscountTotal() {
        return discountTotal;
    }

    public BigDecimal getFreight() {
        return freight;
    }

    public BigDecimal getOtherCharges() {
        return otherCharges;
    }

    public BigDecimal getRoundOff() {
        return roundOff;
    }

    public BigDecimal getGrandTotal() {
        return grandTotal;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }

    public String getReverseReason() {
        return reverseReason;
    }
}
