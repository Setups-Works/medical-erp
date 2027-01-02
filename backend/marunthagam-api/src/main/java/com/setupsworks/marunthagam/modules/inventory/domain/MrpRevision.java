package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * The new price a manufacturer notified for one batch ({@code batchNo} and {@code expiryDate}) or, with both null, every
 * batch of a medicine (INV-19). Scheduled until its day comes; then applied, or cancelled before.
 */
@Entity
@Table(name = "mrp_revision")
public class MrpRevision extends CreatedRow {

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiryDate;

    @Column(name = "new_mrp", nullable = false, updatable = false)
    private BigDecimal newMrp;

    @Column(name = "new_ptr", updatable = false)
    private BigDecimal newPtr;

    @Column(name = "new_pts", updatable = false)
    private BigDecimal newPts;

    @Column(name = "effective_from", nullable = false, updatable = false)
    private LocalDate effectiveFrom;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(nullable = false)
    private String status = "SCHEDULED";

    @Column(name = "applied_at")
    private Instant appliedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected MrpRevision() {
    }

    public MrpRevision(UUID tenantId, UUID itemId, String batchNo, LocalDate expiryDate, BigDecimal newMrp, BigDecimal newPtr,
            BigDecimal newPts, LocalDate effectiveFrom, String reason, UUID by, Instant now) {
        super(tenantId, by, now);
        this.itemId = itemId;
        this.batchNo = batchNo;
        this.expiryDate = expiryDate;
        this.newMrp = newMrp;
        this.newPtr = newPtr;
        this.newPts = newPts;
        this.effectiveFrom = effectiveFrom;
        this.reason = reason;
        this.updatedAt = getCreatedAt();
        this.updatedBy = by;
    }

    public void applied(UUID by, Instant now) {
        this.status = "APPLIED";
        this.appliedAt = now;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void cancel(UUID by, Instant now) {
        this.status = "CANCELLED";
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public boolean isScheduled() {
        return "SCHEDULED".equals(status);
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public BigDecimal getNewMrp() {
        return newMrp;
    }

    public BigDecimal getNewPtr() {
        return newPtr;
    }

    public BigDecimal getNewPts() {
        return newPts;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public String getReason() {
        return reason;
    }

    public String getStatus() {
        return status;
    }
}
