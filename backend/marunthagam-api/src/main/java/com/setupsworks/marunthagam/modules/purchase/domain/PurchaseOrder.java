package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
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

/** What the pharmacy asks a supplier for (PUR-01). Only a DRAFT changes; an order is never deleted. */
@Entity
@Table(name = "purchase_order")
public class PurchaseOrder extends TenantScopedEntity {

    /** What the person may still change while the order is a draft. */
    public record Content(PurchaseSupplier supplier, LocalDate expectedDate, String notes, BigDecimal subtotal) {
    }

    /** The number and day the order was given. */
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

    @Column(name = "expected_date")
    private LocalDate expectedDate;

    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PurchaseOrderStatus status = PurchaseOrderStatus.DRAFT;

    @Column(nullable = false)
    private BigDecimal subtotal;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected PurchaseOrder() {
    }

    public PurchaseOrder(UUID tenantId, PurchaseBranch branch, Numbers numbers, Content content, UUID idempotencyKey,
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

    public void issue(UUID by, Instant now) {
        this.status = PurchaseOrderStatus.ISSUED;
        touched(by, now);
        this.issuedAt = getUpdatedAt();
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = PurchaseOrderStatus.CANCELLED;
        this.cancelReason = reason;
        touched(by, now);
        this.cancelledAt = getUpdatedAt();
    }

    private void set(Content content) {
        this.supplier = content.supplier();
        this.expectedDate = content.expectedDate();
        this.notes = content.notes();
        this.subtotal = content.subtotal();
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

    public LocalDate getExpectedDate() {
        return expectedDate;
    }

    public String getNotes() {
        return notes;
    }

    public PurchaseOrderStatus getStatus() {
        return status;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
