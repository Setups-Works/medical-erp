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

/** An outlet's request for stock (PUR-20). Only a DRAFT changes. */
@Entity
@Table(name = "indent")
public class Indent extends TenantScopedEntity {

    /** What the outlet may still change while the indent is a draft. */
    public record Content(LocalDate neededBy, String source, String notes) {
    }

    /** The number and day the indent was given. */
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

    @Column(name = "needed_by")
    private LocalDate neededBy;

    @Column(nullable = false)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IndentStatus status = IndentStatus.DRAFT;

    private String notes;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "submitted_by")
    private UUID submittedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    protected Indent() {
    }

    public Indent(UUID tenantId, PurchaseBranch branch, Numbers numbers, Content content, UUID idempotencyKey, UUID by,
            Instant now) {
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

    public void submit(UUID by, Instant now) {
        this.status = IndentStatus.SUBMITTED;
        this.submittedBy = by;
        touched(by, now);
        this.submittedAt = getUpdatedAt();
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = IndentStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledBy = by;
        touched(by, now);
        this.cancelledAt = getUpdatedAt();
    }

    /** After head office handled lines; an indent that is not open stays as it is. */
    public void follow(IndentStatus fitting, UUID by, Instant now) {
        if (status.isOpen()) {
            this.status = fitting;
            touched(by, now);
        }
    }

    private void set(Content content) {
        this.neededBy = content.neededBy();
        this.source = content.source();
        this.notes = content.notes();
    }

    public PurchaseBranch getBranch() {
        return branch;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public LocalDate getNeededBy() {
        return neededBy;
    }

    public String getSource() {
        return source;
    }

    public IndentStatus getStatus() {
        return status;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
