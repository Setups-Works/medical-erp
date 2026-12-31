package com.setupsworks.marunthagam.modules.compliance.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One destroyed batch, with its names as they were on the write-off. */
@Entity
@Table(name = "stock_destruction_line")
public class StockDestructionLine {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "destruction_id", nullable = false, updatable = false)
    private StockDestruction destruction;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "adjustment_line_id", nullable = false, updatable = false)
    private UUID adjustmentLineId;

    @Column(name = "batch_id", nullable = false, updatable = false)
    private UUID batchId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiry;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    protected StockDestructionLine() {
    }

    StockDestructionLine(StockDestruction destruction, int lineNo, UUID adjustmentLineId, UUID batchId, UUID itemId,
            String itemName, String batchNo, LocalDate expiry, BigDecimal qty) {
        this.id = Uuids.v7();
        this.tenantId = destruction.getTenantId();
        this.destruction = destruction;
        this.lineNo = lineNo;
        this.adjustmentLineId = adjustmentLineId;
        this.batchId = batchId;
        this.itemId = itemId;
        this.itemName = itemName;
        this.batchNo = batchNo;
        this.expiry = expiry;
        this.qty = qty;
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getAdjustmentLineId() {
        return adjustmentLineId;
    }

    public UUID getBatchId() {
        return batchId;
    }

    public String getItemName() {
        return itemName;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiry() {
        return expiry;
    }

    public BigDecimal getQty() {
        return qty;
    }
}
