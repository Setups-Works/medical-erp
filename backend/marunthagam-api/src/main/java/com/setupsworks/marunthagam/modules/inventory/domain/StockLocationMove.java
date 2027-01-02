package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Stock moved between two warehouses of a branch (null = not assigned to one). Written once, never changed (MKT-06). */
@Entity
@Table(name = "stock_location_move")
public class StockLocationMove extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "from_warehouse_id", updatable = false)
    private UUID fromWarehouseId;

    @Column(name = "to_warehouse_id", updatable = false)
    private UUID toWarehouseId;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "note", updatable = false)
    private String note;

    @Column(name = "idempotency_key", updatable = false)
    private String idempotencyKey;

    @Column(name = "request_hash", updatable = false)
    private String requestHash;

    protected StockLocationMove() {
    }

    public StockLocationMove(UUID tenantId, UUID branchId, UUID batchId, UUID fromWarehouseId, UUID toWarehouseId,
            BigDecimal qty, String note, String idempotencyKey, String requestHash, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.batchId = batchId;
        this.fromWarehouseId = fromWarehouseId;
        this.toWarehouseId = toWarehouseId;
        this.qty = qty;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public UUID getFromWarehouseId() {
        return fromWarehouseId;
    }

    public UUID getToWarehouseId() {
        return toWarehouseId;
    }

    public BigDecimal getQty() {
        return qty;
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
}
