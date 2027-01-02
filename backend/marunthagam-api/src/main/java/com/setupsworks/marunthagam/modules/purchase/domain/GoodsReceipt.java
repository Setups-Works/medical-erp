package com.setupsworks.marunthagam.modules.purchase.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** What arrived from a supplier (PUR-03). A DRAFT may change or be CANCELLED; it moves no stock. */
@Entity
@Table(name = "goods_receipt")
public class GoodsReceipt extends TenantScopedEntity {

    /** What the person may still change while the note is a draft. */
    public record Content(PurchaseSupplier supplier, String challanNo, LocalDate challanDate, String notes) {
    }

    /** The number and day the note was given. */
    public record Numbers(UUID fyId, String docNo, LocalDate docDate) {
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

    @Column(name = "supplier_challan_no")
    private String challanNo;

    @Column(name = "supplier_challan_date")
    private LocalDate challanDate;

    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private GoodsReceiptStatus status = GoodsReceiptStatus.DRAFT;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected GoodsReceipt() {
    }

    public GoodsReceipt(UUID tenantId, PurchaseBranch branch, Numbers numbers, Content content, UUID idempotencyKey,
            UUID by, Instant now) {
        super(tenantId, by, now);
        this.branch = branch;
        this.fyId = numbers.fyId();
        this.docNo = numbers.docNo();
        this.docDate = numbers.docDate();
        this.idempotencyKey = idempotencyKey;
        set(content);
    }

    public void change(Content content, UUID by, Instant now) {
        set(content);
        touched(by, now);
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = GoodsReceiptStatus.CANCELLED;
        this.cancelReason = reason;
        touched(by, now);
        this.cancelledAt = getUpdatedAt();
    }

    private void set(Content content) {
        this.supplier = content.supplier();
        this.challanNo = content.challanNo();
        this.challanDate = content.challanDate();
        this.notes = content.notes();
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

    public String getChallanNo() {
        return challanNo;
    }

    public LocalDate getChallanDate() {
        return challanDate;
    }

    public String getNotes() {
        return notes;
    }

    public GoodsReceiptStatus getStatus() {
        return status;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
