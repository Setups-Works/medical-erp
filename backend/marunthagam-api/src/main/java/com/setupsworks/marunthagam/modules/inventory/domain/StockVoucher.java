package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Stock received or given out without a purchase or a sale (IJX-01). Posted at once, never edited, only reversed. */
@Entity
@Table(name = "stock_voucher")
public class StockVoucher extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "direction", nullable = false, updatable = false)
    private String direction;

    @Column(name = "reason_code", nullable = false, updatable = false)
    private String reasonCode;

    @Column(name = "party_name", updatable = false)
    private String partyName;

    @Column(name = "reference", updatable = false)
    private String reference;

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

    protected StockVoucher() {
    }

    public StockVoucher(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, String direction,
            String reasonCode, String partyName, String reference, String notes, UUID idempotencyKey, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.fyId = fyId;
        this.docNo = docNo;
        this.docDate = docDate;
        this.direction = direction;
        this.reasonCode = reasonCode;
        this.partyName = partyName;
        this.reference = reference;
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

    public boolean isInward() {
        return "IN".equals(direction);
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

    public String getDirection() {
        return direction;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getPartyName() {
        return partyName;
    }

    public String getReference() {
        return reference;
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
