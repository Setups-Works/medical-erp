package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Stock on its way from one branch to another (INV-08): in transit until the receiver confirms or the sender takes it back. */
@Entity
@Table(name = "stock_transfer")
public class StockTransfer extends TenantScopedEntity {

    public static final String IN_TRANSIT = "IN_TRANSIT";
    public static final String RECEIVED = "RECEIVED";
    public static final String CANCELLED = "CANCELLED";

    @Column(name = "from_branch_id", nullable = false, updatable = false)
    private UUID fromBranchId;

    @Column(name = "to_branch_id", nullable = false, updatable = false)
    private UUID toBranchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Column(name = "notes", updatable = false)
    private String notes;

    @Column(name = "indent_id", updatable = false)
    private UUID indentId;

    @Column(name = "status", nullable = false)
    private String status = IN_TRANSIT;

    @Column(name = "dispatched_at", nullable = false)
    private Instant dispatchedAt;

    @Column(name = "dispatched_by")
    private UUID dispatchedBy;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "received_by")
    private UUID receivedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private UUID cancelledBy;

    @Column(name = "cancel_reason")
    private String cancelReason;

    protected StockTransfer() {
    }

    public StockTransfer(UUID tenantId, UUID fromBranchId, UUID toBranchId, UUID fyId, String docNo,
            LocalDate docDate, String notes, UUID indentId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.fromBranchId = fromBranchId;
        this.toBranchId = toBranchId;
        this.fyId = fyId;
        this.docNo = docNo;
        this.docDate = docDate;
        this.notes = notes;
        this.indentId = indentId;
        this.dispatchedAt = now;
        this.dispatchedBy = by;
    }

    public void receive(UUID by, Instant now) {
        this.status = RECEIVED;
        this.receivedAt = now;
        this.receivedBy = by;
        touched(by, now);
    }

    public void cancel(String reason, UUID by, Instant now) {
        this.status = CANCELLED;
        this.cancelledAt = now;
        this.cancelledBy = by;
        this.cancelReason = reason;
        touched(by, now);
    }

    public boolean isInTransit() {
        return IN_TRANSIT.equals(status);
    }

    public UUID getFromBranchId() {
        return fromBranchId;
    }

    public UUID getToBranchId() {
        return toBranchId;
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

    public UUID getIndentId() {
        return indentId;
    }

    public String getStatus() {
        return status;
    }

    public Instant getDispatchedAt() {
        return dispatchedAt;
    }

    public UUID getDispatchedBy() {
        return dispatchedBy;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public UUID getReceivedBy() {
        return receivedBy;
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
