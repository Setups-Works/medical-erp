package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One numbered leaf of a cheque book. UNUSED becomes ISSUED (then CLEARED or CANCELLED) or VOID. A number is never used
 * again.
 */
@Entity
@Table(name = "cheque_leaf")
public class ChequeLeaf extends TenantScopedEntity {

    public enum Status { UNUSED, ISSUED, CLEARED, CANCELLED, VOID }

    /** What is written on the cheque; the supplier payment and the memo may be null. */
    public record Written(String payee, BigDecimal amount, LocalDate chequeDate, UUID supplierPaymentId, String memo) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false, updatable = false)
    private ChequeBook book;

    @Column(name = "leaf_no", nullable = false, updatable = false)
    private int leafNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column
    private String payee;

    @Column
    private BigDecimal amount;

    @Column(name = "cheque_date")
    private LocalDate chequeDate;

    @Column(name = "supplier_payment_id")
    private UUID supplierPaymentId;

    @Column
    private String memo;

    /** Why it was cancelled or voided. */
    @Column
    private String reason;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "cleared_at")
    private Instant clearedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    protected ChequeLeaf() {
    }

    public ChequeLeaf(ChequeBook book, int leafNo, UUID by, Instant now) {
        super(book.getTenantId(), by, now);
        this.book = book;
        this.leafNo = leafNo;
        this.status = Status.UNUSED;
    }

    public void issue(Written w, UUID idempotencyKey, UUID by, Instant now) {
        move(Status.UNUSED, Status.ISSUED, by, now);
        this.payee = w.payee();
        this.amount = w.amount();
        this.chequeDate = w.chequeDate();
        this.supplierPaymentId = w.supplierPaymentId();
        this.memo = w.memo();
        this.idempotencyKey = idempotencyKey;
        this.issuedAt = getUpdatedAt();
    }

    public void clear(UUID by, Instant now) {
        move(Status.ISSUED, Status.CLEARED, by, now);
        this.clearedAt = getUpdatedAt();
    }

    public void cancel(String reason, UUID by, Instant now) {
        move(Status.ISSUED, Status.CANCELLED, by, now);
        this.reason = reason;
        this.closedAt = getUpdatedAt();
    }

    /** Spoiled or lost before it was written. */
    public void spoil(String reason, UUID by, Instant now) {
        move(Status.UNUSED, Status.VOID, by, now);
        this.reason = reason;
        this.closedAt = getUpdatedAt();
    }

    private void move(Status from, Status to, UUID by, Instant now) {
        if (status != from) {
            throw new IllegalStateException("The leaf is " + status + ", not " + from);
        }
        this.status = to;
        touched(by, now);
    }

    /** The number as it is printed. */
    public String getNumber() {
        return book.printed(leafNo);
    }

    public ChequeBook getBook() {
        return book;
    }

    public int getLeafNo() {
        return leafNo;
    }

    public Status getStatus() {
        return status;
    }

    public String getPayee() {
        return payee;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getChequeDate() {
        return chequeDate;
    }

    public UUID getSupplierPaymentId() {
        return supplierPaymentId;
    }

    public String getMemo() {
        return memo;
    }

    public String getReason() {
        return reason;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getClearedAt() {
        return clearedAt;
    }
}
