package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * One batch of a medicine at a branch: its block status, category and prices. Batches are created by the stock ledger
 * ({@code StockLedger}), never here; the medicine, branch, number and expiry date never change.
 */
@Entity
@Table(name = "batch")
public class StockBatch extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", nullable = false, updatable = false)
    private LocalDate expiryDate;

    @Column(nullable = false)
    private BigDecimal mrp;

    @Column
    private BigDecimal ptr;

    @Column
    private BigDecimal pts;

    @Column(name = "selling_rate")
    private BigDecimal sellingRate;

    /** A {@link BatchStatus}. */
    @Column(nullable = false)
    private String status;

    @Column(name = "block_reason")
    private String blockReason;

    @Column(name = "batch_category_id")
    private UUID categoryId;

    protected StockBatch() {
    }

    /** {@code reason} is kept only while the batch is blocked or recalled. */
    public void changeStatus(BatchStatus to, String reason, UUID by, Instant now) {
        this.status = to.name();
        this.blockReason = to == BatchStatus.ACTIVE ? null : reason;
        touched(by, now);
    }

    public void changeCategory(UUID categoryId, UUID by, Instant now) {
        this.categoryId = categoryId;
        touched(by, now);
    }

    public void reprice(MrpChange to, UUID by, Instant now) {
        this.mrp = to.mrp();
        this.ptr = to.ptr();
        this.pts = to.pts();
        this.sellingRate = to.sellingRate();
        touched(by, now);
    }

    public UUID getBranchId() {
        return branchId;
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

    public String getStatus() {
        return status;
    }

    public UUID getCategoryId() {
        return categoryId;
    }
}
