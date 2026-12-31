package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A contra voucher (PTY-25) or an interest note (PTY-29). It is never edited, only reversed. */
@Entity
@Table(name = "party_adjustment")
public class PartyAdjustment extends TenantScopedEntity {

    public static final String CONTRA = "CONTRA";
    public static final String INTEREST_NOTE = "INTEREST_NOTE";
    private static final String REVERSED = "REVERSED";

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID yearId;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "supplier_id", updatable = false)
    private UUID supplierId;

    @Column(name = "amount", nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "narration", updatable = false)
    private String narration;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false)
    private String requestHash;

    @Column(name = "interest_as_of")
    private LocalDate interestAsOf;

    @Column(name = "interest_pct")
    private BigDecimal interestPct;

    @Column(name = "interest_basis")
    private String interestBasis;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "lines", columnDefinition = "jsonb")
    private InterestSnapshot interest;

    @Column(name = "status", nullable = false)
    private String status = "POSTED";

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reversal_reason")
    private String reversalReason;

    protected PartyAdjustment() {
    }

    public PartyAdjustment(UUID tenantId, UUID branchId, UUID yearId, String kind, String docNo, LocalDate docDate,
            UUID customerId, UUID supplierId, BigDecimal amount, String narration, String idempotencyKey,
            String requestHash, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.yearId = yearId;
        this.kind = kind;
        this.docNo = docNo;
        this.docDate = docDate;
        this.customerId = customerId;
        this.supplierId = supplierId;
        this.amount = amount;
        this.narration = narration;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    /** An interest note keeps the rate and the bills it was worked out from; called before it is saved. */
    public void chargeInterest(LocalDate asOf, BigDecimal pct, String basis, InterestSnapshot snapshot) {
        interestAsOf = asOf;
        interestPct = pct;
        interestBasis = basis;
        interest = snapshot;
    }

    public void reverse(String reason, UUID by, Instant now) {
        status = REVERSED;
        reversedAt = now;
        reversedBy = by;
        reversalReason = reason;
        touched(by, now);
    }

    public boolean isReversed() {
        return REVERSED.equals(status);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getYearId() {
        return yearId;
    }

    public String getKind() {
        return kind;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getNarration() {
        return narration;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public LocalDate getInterestAsOf() {
        return interestAsOf;
    }

    public BigDecimal getInterestPct() {
        return interestPct;
    }

    public String getInterestBasis() {
        return interestBasis;
    }

    public InterestSnapshot getInterest() {
        return interest;
    }

    public String getStatus() {
        return status;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }

    public UUID getReversedBy() {
        return reversedBy;
    }

    public String getReversalReason() {
        return reversalReason;
    }
}
