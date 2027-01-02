package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A manual change of stock (INV-07) that waits for a second person. Once decided it is final. */
@Entity
@Table(name = "stock_adjustment")
public class StockAdjustment extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "reason_code", nullable = false, updatable = false)
    private String reasonCode;

    @Column(name = "note", nullable = false, updatable = false)
    private String note;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false)
    private String requestHash;

    @Column(name = "status", nullable = false)
    private String status = AdjustmentStatus.PENDING_APPROVAL.name();

    @Column(name = "decided_by")
    private UUID decidedBy;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_note")
    private String decisionNote;

    protected StockAdjustment() {
    }

    public StockAdjustment(UUID tenantId, UUID branchId, UUID fyId, String docNo, String reasonCode, String note,
            String idempotencyKey, String requestHash, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.fyId = fyId;
        this.docNo = docNo;
        this.reasonCode = reasonCode;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    /** From pending to approved, rejected or cancelled; the service has checked who may. */
    public void decide(AdjustmentStatus to, String note, UUID by, Instant now) {
        this.status = to.name();
        this.decidedBy = by;
        this.decidedAt = now;
        this.decisionNote = note;
        touched(by, now);
    }

    public boolean isPending() {
        return AdjustmentStatus.PENDING_APPROVAL.name().equals(status);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getNote() {
        return note;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public String getStatus() {
        return status;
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
