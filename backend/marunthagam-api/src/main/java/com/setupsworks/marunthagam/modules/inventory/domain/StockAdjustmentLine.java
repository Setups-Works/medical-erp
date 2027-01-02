package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One batch of a {@link StockAdjustment}. Can only change while the adjustment is pending (a database trigger too). */
@Entity
@Table(name = "stock_adjustment_line")
public class StockAdjustmentLine extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "adjustment_id", nullable = false, updatable = false)
    private UUID adjustmentId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_code", nullable = false, updatable = false)
    private String itemCode;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "qty_change", nullable = false, updatable = false)
    private BigDecimal qtyChange;

    @Column(name = "qty_before")
    private BigDecimal qtyBefore;

    @Column(name = "qty_after")
    private BigDecimal qtyAfter;

    protected StockAdjustmentLine() {
    }

    public StockAdjustmentLine(UUID tenantId, UUID branchId, UUID adjustmentId, int lineNo, UUID batchId, UUID itemId,
            String itemCode, String itemName, String batchNo, BigDecimal qtyChange, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.adjustmentId = adjustmentId;
        this.lineNo = lineNo;
        this.batchId = batchId;
        this.itemId = itemId;
        this.itemCode = itemCode;
        this.itemName = itemName;
        this.batchNo = batchNo;
        this.qtyChange = qtyChange;
    }

    /** What the batch held before and after this line was applied. */
    public void applied(BigDecimal before, BigDecimal after, UUID by, Instant now) {
        this.qtyBefore = before;
        this.qtyAfter = after;
        touched(by, now);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getAdjustmentId() {
        return adjustmentId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getItemCode() {
        return itemCode;
    }

    public String getItemName() {
        return itemName;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public BigDecimal getQtyChange() {
        return qtyChange;
    }

    public BigDecimal getQtyBefore() {
        return qtyBefore;
    }

    public BigDecimal getQtyAfter() {
        return qtyAfter;
    }
}
