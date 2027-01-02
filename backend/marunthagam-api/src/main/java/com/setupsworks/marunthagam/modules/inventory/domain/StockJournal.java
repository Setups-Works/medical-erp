package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A conversion or repacking of stock (IJX-02). Posted at once, never edited, only reversed. */
@Entity
@Table(name = "stock_journal")
public class StockJournal extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "notes", updatable = false)
    private String notes;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "status", nullable = false)
    private String status = "POSTED";

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reverse_reason")
    private String reverseReason;

    protected StockJournal() {
    }

    public StockJournal(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, String notes,
            UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.fyId = fyId;
        this.docNo = docNo;
        this.docDate = docDate;
        this.notes = notes;
        this.idempotencyKey = idempotencyKey;
    }

    public void reverse(String reason, UUID by, Instant now) {
        this.status = "REVERSED";
        this.reversedAt = now;
        this.reversedBy = by;
        this.reverseReason = reason;
        touched(by, now);
    }

    public boolean isPosted() {
        return "POSTED".equals(status);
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

    public String getNotes() {
        return notes;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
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

    public String getReverseReason() {
        return reverseReason;
    }
}
