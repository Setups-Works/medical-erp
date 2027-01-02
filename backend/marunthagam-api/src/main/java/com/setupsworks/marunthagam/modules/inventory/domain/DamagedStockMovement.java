package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One movement of goods that can't be sold but are still in the shop (MKT-04). Insert only; its balance moves with it. */
@Entity
@Table(name = "damaged_stock_movement")
public class DamagedStockMovement extends TenantRow {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "qty_change", nullable = false, updatable = false)
    private BigDecimal qtyChange;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "source_line_id", updatable = false)
    private UUID sourceLineId;

    @Column(name = "note", updatable = false)
    private String note;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    protected DamagedStockMovement() {
    }

    public DamagedStockMovement(UUID tenantId, UUID branchId, UUID batchId, BigDecimal qtyChange, String kind,
            UUID sourceId, UUID sourceLineId, String note, UUID idempotencyKey, Instant occurredAt, UUID createdBy) {
        super(tenantId);
        this.branchId = branchId;
        this.batchId = batchId;
        this.qtyChange = qtyChange;
        this.kind = kind;
        this.sourceId = sourceId;
        this.sourceLineId = sourceLineId;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.occurredAt = occurredAt;
        this.createdBy = createdBy;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public BigDecimal getQtyChange() {
        return qtyChange;
    }

    public String getKind() {
        return kind;
    }

    public UUID getSourceId() {
        return sourceId;
    }

    public UUID getSourceLineId() {
        return sourceLineId;
    }

    public String getNote() {
        return note;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getOccurredAt() {
        return occurredAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
