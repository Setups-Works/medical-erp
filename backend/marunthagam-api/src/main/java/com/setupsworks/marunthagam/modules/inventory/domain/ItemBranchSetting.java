package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The reorder level of a medicine at a branch (INV-06): minimum, maximum and fixed order quantity. */
@Entity
@Table(name = "item_branch_setting")
public class ItemBranchSetting extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "min_qty", nullable = false)
    private BigDecimal minQty;

    @Column(name = "max_qty")
    private BigDecimal maxQty;

    @Column(name = "reorder_qty")
    private BigDecimal reorderQty;

    protected ItemBranchSetting() {
    }

    public ItemBranchSetting(UUID tenantId, UUID branchId, UUID itemId, BigDecimal minQty, BigDecimal maxQty,
            BigDecimal reorderQty, UUID by, Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.itemId = itemId;
        this.minQty = minQty;
        this.maxQty = maxQty;
        this.reorderQty = reorderQty;
    }

    public void change(BigDecimal minQty, BigDecimal maxQty, BigDecimal reorderQty, UUID by, Instant now) {
        this.minQty = minQty;
        this.maxQty = maxQty;
        this.reorderQty = reorderQty;
        touched(by, now);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public BigDecimal getMinQty() {
        return minQty;
    }

    public BigDecimal getMaxQty() {
        return maxQty;
    }

    public BigDecimal getReorderQty() {
        return reorderQty;
    }
}
