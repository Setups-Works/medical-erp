package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** The stock of one item at one branch as a year closing found it. */
@Entity
@Immutable
@Table(name = "fy_closing_stock")
public class YearClosingStock {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "closing_id", nullable = false)
    private YearClosing closing;

    @Column(name = "branch_id", nullable = false)
    private UUID branchId;

    @Column(name = "item_id", nullable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false)
    private String itemName;

    @Column(name = "qty", nullable = false)
    private BigDecimal qty;

    @Column(name = "value", nullable = false)
    private BigDecimal value;

    protected YearClosingStock() {
    }

    YearClosingStock(YearClosing closing, UUID branchId, UUID itemId, String itemName, BigDecimal qty, BigDecimal value) {
        this.id = Uuids.v7();
        this.tenantId = closing.getTenantId();
        this.closing = closing;
        this.branchId = branchId;
        this.itemId = itemId;
        this.itemName = itemName;
        this.qty = qty;
        this.value = value;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getValue() {
        return value;
    }
}
