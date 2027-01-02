package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A physical stock count (INV-09): a snapshot of what the system holds, what was counted, and once posted the differences. */
@Entity
@Table(name = "stock_count")
public class StockCount extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "scope", nullable = false, updatable = false)
    private String scope;

    @Column(name = "notes", updatable = false)
    private String notes;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "status", nullable = false)
    private String status = "COUNTING";

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "posted_by")
    private UUID postedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    protected StockCount() {
    }

    public StockCount(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, String scope,
            String notes, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.fyId = fyId;
        this.docNo = docNo;
        this.docDate = docDate;
        this.scope = scope;
        this.notes = notes;
        this.idempotencyKey = idempotencyKey;
    }

    /** Its counted quantities were changed: a new version, so nobody posts over them unseen. */
    public void entered(UUID by, Instant now) {
        touched(by, now);
    }

    public void post(UUID by, Instant now) {
        this.status = "POSTED";
        this.postedAt = now;
        this.postedBy = by;
        touched(by, now);
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = "CANCELLED";
        this.cancelledAt = now;
        this.cancelledBy = by;
        this.cancelReason = reason;
        touched(by, now);
    }

    public boolean isCounting() {
        return "COUNTING".equals(status);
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

    public LocalDate getDocDate() {
        return docDate;
    }

    public String getScope() {
        return scope;
    }

    public String getNotes() {
        return notes;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getStatus() {
        return status;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public UUID getPostedBy() {
        return postedBy;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public UUID getCancelledBy() {
        return cancelledBy;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
