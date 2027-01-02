package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One batch on a stock count: what the system held when the count began and what was found. */
@Entity
@Table(name = "stock_count_line")
public class StockCountLine extends CreatedRow {

    @Column(name = "count_id", nullable = false, updatable = false)
    private UUID countId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", nullable = false, updatable = false)
    private LocalDate expiryDate;

    @Column(name = "unit_cost", nullable = false, updatable = false)
    private BigDecimal unitCost;

    @Column(name = "system_qty", nullable = false, updatable = false)
    private BigDecimal systemQty;

    @Column(name = "counted_qty")
    private BigDecimal countedQty;

    @Column(name = "variance_qty")
    private BigDecimal varianceQty;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected StockCountLine() {
    }

    public StockCountLine(UUID tenantId, UUID countId, int lineNo, UUID itemId, UUID batchId, String batchNo,
            LocalDate expiryDate, BigDecimal unitCost, BigDecimal systemQty, UUID by, Instant now) {
        super(tenantId, by, now);
        this.countId = countId;
        this.lineNo = lineNo;
        this.itemId = itemId;
        this.batchId = batchId;
        this.batchNo = batchNo;
        this.expiryDate = expiryDate;
        this.unitCost = unitCost;
        this.systemQty = systemQty;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    /** What was found on the shelf; null clears it. */
    public void counted(BigDecimal qty, UUID by, Instant now) {
        this.countedQty = qty;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    /** Counted minus the snapshot, as posted to the ledger. */
    public void differs(BigDecimal variance) {
        this.varianceQty = variance;
    }

    public UUID getCountId() {
        return countId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getItemId() {
        return itemId;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getSystemQty() {
        return systemQty;
    }

    public BigDecimal getCountedQty() {
        return countedQty;
    }

    public BigDecimal getVarianceQty() {
        return varianceQty;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getUpdatedBy() {
        return updatedBy;
    }
}
