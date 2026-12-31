package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher.Sealed;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

/**
 * A supplier's bank account waiting for (or past) a second person's decision (PTY-20). Its number is sealed for the
 * account it will become, and is only ever copied there.
 */
@Entity
@Table(name = "party_bank_change")
@DynamicUpdate
public class SupplierBankChange extends TenantScopedEntity {

    /** REPLACE the primary account, or ADD an extra one. */
    public enum Kind { REPLACE, ADD }

    public enum Status { PENDING, APPROVED, REJECTED, WITHDRAWN }

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID supplierId;

    @Column(name = "target_account_id", nullable = false, updatable = false)
    private UUID targetAccountId;

    /** The version of the account to replace; null when there was none. */
    @Column(name = "base_version", updatable = false)
    private Long baseVersion;

    @Embedded
    private BankDetails details;

    @Embedded
    private Sealed number;

    @Column(name = "upi_id", updatable = false)
    private String upiId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private UUID requestedBy;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note")
    private String decisionNote;

    protected SupplierBankChange() {
    }

    public SupplierBankChange(UUID tenantId, UUID supplierId, UUID targetAccountId, Long baseVersion, Kind kind,
            BankDetails details, Sealed number, String upiId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.supplierId = supplierId;
        this.targetAccountId = targetAccountId;
        this.baseVersion = baseVersion;
        this.kind = kind;
        this.details = details;
        this.number = number;
        this.upiId = upiId;
        this.status = Status.PENDING;
        this.requestedBy = by;
        this.requestedAt = getCreatedAt();
    }

    public void decide(Status decision, String note, UUID by, Instant now) {
        if (status != Status.PENDING) {
            throw new IllegalStateException("The bank change is already " + status);
        }
        this.status = decision;
        this.decisionNote = note;
        touched(by, now);
        this.decidedBy = by;
        this.decidedAt = getUpdatedAt();
    }

    public boolean isPending() {
        return status == Status.PENDING;
    }

    public boolean isExtra() {
        return kind == Kind.ADD;
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getTargetAccountId() {
        return targetAccountId;
    }

    public Long getBaseVersion() {
        return baseVersion;
    }

    public BankDetails getDetails() {
        return details;
    }

    public Sealed getNumber() {
        return number;
    }

    public String getUpiId() {
        return upiId;
    }

    public Kind getKind() {
        return kind;
    }

    public UUID getRequestedBy() {
        return requestedBy;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public UUID getDecidedBy() {
        return decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public String getDecisionNote() {
        return decisionNote;
    }
}
