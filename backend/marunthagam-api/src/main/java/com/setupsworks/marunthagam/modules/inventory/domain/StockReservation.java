package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A claim on stock for an order, a held bill or by hand (INV-17). It never moves stock. */
@Entity
@Table(name = "stock_reservation")
public class StockReservation extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "source_type", nullable = false, updatable = false)
    private String sourceType;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "reference", updatable = false)
    private String reference;

    @Column(name = "expires_on", updatable = false)
    private LocalDate expiresOn;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "status", nullable = false)
    private String status = "ACTIVE";

    @Column(name = "released_at")
    private Instant releasedAt;

    @Column(name = "released_by")
    private UUID releasedBy;

    @Column(name = "release_reason")
    private String releaseReason;

    protected StockReservation() {
    }

    public StockReservation(UUID tenantId, UUID branchId, UUID itemId, BigDecimal qty, String sourceType,
            UUID sourceId, String reference, LocalDate expiresOn, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.itemId = itemId;
        this.qty = qty;
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.reference = reference;
        this.expiresOn = expiresOn;
        this.idempotencyKey = idempotencyKey;
    }

    public void release(String reason, UUID by, Instant now) {
        this.status = "RELEASED";
        this.releasedAt = now;
        this.releasedBy = by;
        this.releaseReason = reason;
        touched(by, now);
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public boolean isManual() {
        return "MANUAL".equals(sourceType);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public String getSourceType() {
        return sourceType;
    }

    public UUID getSourceId() {
        return sourceId;
    }

    public String getReference() {
        return reference;
    }

    public LocalDate getExpiresOn() {
        return expiresOn;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getStatus() {
        return status;
    }

    public Instant getReleasedAt() {
        return releasedAt;
    }

    public UUID getReleasedBy() {
        return releasedBy;
    }

    public String getReleaseReason() {
        return releaseReason;
    }
}
