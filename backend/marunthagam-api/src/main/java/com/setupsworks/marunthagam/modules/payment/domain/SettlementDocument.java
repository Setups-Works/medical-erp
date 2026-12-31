package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.MappedSuperclass;

/**
 * Money that settles bills: what a payment to a supplier and a receipt from a customer have in common. Once recorded
 * only its status moves (a database trigger guards that too): a cheque is cleared, a wrong document is reversed for good.
 */
@MappedSuperclass
public abstract class SettlementDocument extends TenantScopedEntity {

    /** What is written down when the document is recorded; none of it changes afterwards. */
    public record Facts(UUID branchId, UUID financialYearId, String docNo, UUID partyId, LocalDate docDate,
            BigDecimal amount, String modeCode, String modeLabel, String reference, ChequeDetails cheque,
            String idempotencyKey, String requestHash) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID financialYearId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    /** The supplier or the customer; the subclass names the column. */
    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    /** The day the money moved; the subclass names the column. */
    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "mode_code", nullable = false, updatable = false)
    private String modeCode;

    @Column(name = "mode_label", nullable = false, updatable = false)
    private String modeLabel;

    @Column(updatable = false)
    private String reference;

    /** Null when no cheque was given. */
    @Embedded
    private ChequeDetails cheque;

    /** The database works it out as well; this is the same answer before the row is read back. */
    @Column(name = "is_pdc", insertable = false, updatable = false)
    private boolean postDated;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SettlementStatus status;

    @Column(name = "cleared_at")
    private Instant clearedAt;

    @Column(name = "cleared_by")
    private UUID clearedBy;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reversal_reason")
    private String reversalReason;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false)
    private String requestHash;

    protected SettlementDocument() {
    }

    protected SettlementDocument(UUID tenantId, Facts f, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = f.branchId();
        this.financialYearId = f.financialYearId();
        this.docNo = f.docNo();
        this.partyId = f.partyId();
        this.docDate = f.docDate();
        this.amount = f.amount();
        this.modeCode = f.modeCode();
        this.modeLabel = f.modeLabel();
        this.reference = f.reference();
        this.cheque = f.cheque();
        this.postDated = cheque != null && PaymentRules.isPdc(cheque.chequeDate(), docDate);
        this.status = SettlementStatus.RECORDED;
        this.idempotencyKey = f.idempotencyKey();
        this.requestHash = f.requestHash();
    }

    /** The bank paid the cheque. */
    public void clear(UUID by, Instant now) {
        if (status != SettlementStatus.RECORDED || cheque == null) {
            throw new IllegalStateException("Only a recorded cheque can be cleared");
        }
        this.status = SettlementStatus.CLEARED;
        touched(by, now);
        this.clearedAt = getUpdatedAt();
        this.clearedBy = by;
    }

    public void reverse(String reason, UUID by, Instant now) {
        if (isReversed()) {
            throw new IllegalStateException("Already reversed");
        }
        this.status = SettlementStatus.REVERSED;
        this.reversalReason = reason;
        touched(by, now);
        this.reversedAt = getUpdatedAt();
        this.reversedBy = by;
    }

    public boolean isReversed() {
        return status == SettlementStatus.REVERSED;
    }

    /** A post-dated cheque the bank has not paid yet. */
    public boolean isPendingClearance() {
        return status == SettlementStatus.RECORDED && postDated;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getDocNo() {
        return docNo;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getModeCode() {
        return modeCode;
    }

    public String getModeLabel() {
        return modeLabel;
    }

    public String getReference() {
        return reference;
    }

    public ChequeDetails getCheque() {
        return cheque;
    }

    public boolean isPostDated() {
        return postDated;
    }

    public SettlementStatus getStatus() {
        return status;
    }

    public Instant getClearedAt() {
        return clearedAt;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }

    public String getReversalReason() {
        return reversalReason;
    }

    public String getRequestHash() {
        return requestHash;
    }
}
