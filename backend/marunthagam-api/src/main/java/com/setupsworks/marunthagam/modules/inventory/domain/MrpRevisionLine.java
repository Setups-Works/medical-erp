package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A batch a {@link MrpRevision} reached: its prices before and after, and what was on hand (the packs to relabel). */
@Entity
@Table(name = "mrp_revision_line")
public class MrpRevisionLine extends TenantRow {

    @Column(name = "revision_id", nullable = false, updatable = false)
    private UUID revisionId;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "old_mrp", nullable = false, updatable = false)
    private BigDecimal oldMrp;

    @Column(name = "old_ptr", updatable = false)
    private BigDecimal oldPtr;

    @Column(name = "old_pts", updatable = false)
    private BigDecimal oldPts;

    @Column(name = "old_selling_rate", updatable = false)
    private BigDecimal oldSellingRate;

    @Column(name = "new_mrp", nullable = false, updatable = false)
    private BigDecimal newMrp;

    @Column(name = "new_ptr", updatable = false)
    private BigDecimal newPtr;

    @Column(name = "new_pts", updatable = false)
    private BigDecimal newPts;

    @Column(name = "new_selling_rate", updatable = false)
    private BigDecimal newSellingRate;

    @Column(name = "qty_on_hand", nullable = false, updatable = false)
    private BigDecimal qtyOnHand;

    @Column(name = "changed", nullable = false, updatable = false)
    private boolean changed;

    protected MrpRevisionLine() {
    }

    public MrpRevisionLine(UUID tenantId, UUID revisionId, UUID batchId, UUID branchId, String batchNo,
            BigDecimal oldMrp, BigDecimal oldPtr, BigDecimal oldPts, BigDecimal oldSellingRate, BigDecimal newMrp,
            BigDecimal newPtr, BigDecimal newPts, BigDecimal newSellingRate, BigDecimal qtyOnHand, boolean changed) {
        super(tenantId);
        this.revisionId = revisionId;
        this.batchId = batchId;
        this.branchId = branchId;
        this.batchNo = batchNo;
        this.oldMrp = oldMrp;
        this.oldPtr = oldPtr;
        this.oldPts = oldPts;
        this.oldSellingRate = oldSellingRate;
        this.newMrp = newMrp;
        this.newPtr = newPtr;
        this.newPts = newPts;
        this.newSellingRate = newSellingRate;
        this.qtyOnHand = qtyOnHand;
        this.changed = changed;
    }

    public UUID getRevisionId() {
        return revisionId;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public BigDecimal getOldMrp() {
        return oldMrp;
    }

    public BigDecimal getOldPtr() {
        return oldPtr;
    }

    public BigDecimal getOldPts() {
        return oldPts;
    }

    public BigDecimal getOldSellingRate() {
        return oldSellingRate;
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

    public BigDecimal getNewSellingRate() {
        return newSellingRate;
    }

    public BigDecimal getQtyOnHand() {
        return qtyOnHand;
    }

    public boolean isChanged() {
        return changed;
    }
}
