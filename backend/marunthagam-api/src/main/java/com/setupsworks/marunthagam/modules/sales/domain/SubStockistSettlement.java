package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A settled period: the figures as they stood and the credit note that paid the commission. It posts nothing itself. */
@Entity
@Table(name = "sub_stockist_settlement")
public class SubStockistSettlement extends TenantScopedEntity {

    public enum Status {
        SETTLED, CANCELLED
    }

    /** Checked by the service. */
    public record Content(LocalDate from, LocalDate to, BigDecimal secondaryValue, BigDecimal commissionPercent,
            BigDecimal commissionAmount, int claimsCount, BigDecimal claimsCredited, String creditNoteNo,
            LocalDate creditNoteDate, String notes) {
    }

    @Column(name = "sub_stockist_id", nullable = false, updatable = false)
    private UUID subStockistId;

    @Column(name = "period_from", nullable = false, updatable = false)
    private LocalDate from;

    @Column(name = "period_to", nullable = false, updatable = false)
    private LocalDate to;

    @Column(name = "secondary_value", nullable = false, updatable = false)
    private BigDecimal secondaryValue;

    @Column(name = "commission_percent", nullable = false, updatable = false)
    private BigDecimal commissionPercent;

    @Column(name = "commission_amount", nullable = false, updatable = false)
    private BigDecimal commissionAmount;

    @Column(name = "claims_count", nullable = false, updatable = false)
    private int claimsCount;

    @Column(name = "claims_credited", nullable = false, updatable = false)
    private BigDecimal claimsCredited;

    @Column(name = "credit_note_no", updatable = false)
    private String creditNoteNo;

    @Column(name = "credit_note_date", updatable = false)
    private LocalDate creditNoteDate;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private UUID idempotencyKey;

    protected SubStockistSettlement() {
    }

    public SubStockistSettlement(UUID tenantId, UUID subStockistId, Content c, UUID key, UUID by, Instant now) {
        super(tenantId, by, now);
        this.subStockistId = subStockistId;
        this.from = c.from();
        this.to = c.to();
        this.secondaryValue = c.secondaryValue();
        this.commissionPercent = c.commissionPercent();
        this.commissionAmount = c.commissionAmount();
        this.claimsCount = c.claimsCount();
        this.claimsCredited = c.claimsCredited();
        this.creditNoteNo = c.creditNoteNo();
        this.creditNoteDate = c.creditNoteDate();
        this.notes = c.notes();
        this.status = Status.SETTLED;
        this.idempotencyKey = key;
    }

    public void cancel(String reason, UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
    }

    public UUID getSubStockistId() {
        return subStockistId;
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public BigDecimal getSecondaryValue() {
        return secondaryValue;
    }

    public BigDecimal getCommissionPercent() {
        return commissionPercent;
    }

    public BigDecimal getCommissionAmount() {
        return commissionAmount;
    }

    public int getClaimsCount() {
        return claimsCount;
    }

    public BigDecimal getClaimsCredited() {
        return claimsCredited;
    }

    public String getCreditNoteNo() {
        return creditNoteNo;
    }

    public LocalDate getCreditNoteDate() {
        return creditNoteDate;
    }

    public String getNotes() {
        return notes;
    }

    public Status getStatus() {
        return status;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
