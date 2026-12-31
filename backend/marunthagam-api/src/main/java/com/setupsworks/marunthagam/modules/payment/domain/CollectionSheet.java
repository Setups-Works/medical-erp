package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules.Status;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A numbered round of bills given to one salesman or collector (WHS-21). Only an OPEN sheet changes. */
@Entity
@Table(name = "collection_sheet")
public class CollectionSheet extends TenantScopedEntity {

    /** What a sheet is made with; notes and key may be null. */
    public record Facts(UUID branchId, UUID financialYearId, String docNo, LocalDate sheetDate, UUID salesmanId,
            String notes, UUID idempotencyKey) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID financialYearId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "sheet_date", nullable = false, updatable = false)
    private LocalDate sheetDate;

    @Column(name = "salesman_id", nullable = false, updatable = false)
    private UUID salesmanId;

    @Column(updatable = false)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by")
    private UUID closedBy;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected CollectionSheet() {
    }

    public CollectionSheet(UUID tenantId, Facts facts, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = facts.branchId();
        this.financialYearId = facts.financialYearId();
        this.docNo = facts.docNo();
        this.sheetDate = facts.sheetDate();
        this.salesmanId = facts.salesmanId();
        this.notes = facts.notes();
        this.idempotencyKey = facts.idempotencyKey();
        this.status = Status.OPEN;
    }

    /** Its bills or its collections changed: the sheet gets a new version with them. */
    public void contentChanged(UUID by, Instant now) {
        requireOpen();
        touched(by, now);
    }

    public void close(UUID by, Instant now) {
        requireOpen();
        this.status = Status.CLOSED;
        touched(by, now);
        this.closedAt = getUpdatedAt();
        this.closedBy = by;
    }

    public void cancel(String reason, UUID by, Instant now) {
        requireOpen();
        this.status = Status.CANCELLED;
        touched(by, now);
        this.cancelledAt = getUpdatedAt();
        this.cancelReason = reason;
    }

    private void requireOpen() {
        if (!status.isOpen()) {
            throw new IllegalStateException("The sheet is " + status);
        }
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getSheetDate() {
        return sheetDate;
    }

    public UUID getSalesmanId() {
        return salesmanId;
    }

    public String getNotes() {
        return notes;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }
}
