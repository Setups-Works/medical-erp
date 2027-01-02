package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One batch a stock journal took from ({@code OUT}) or made ({@code IN}). */
@Entity
@Table(name = "stock_journal_line")
public class StockJournalLine extends CreatedRow {

    @Column(name = "journal_id", nullable = false, updatable = false)
    private UUID journalId;

    @Column(name = "side", nullable = false, updatable = false)
    private String side;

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

    @Column(name = "mrp", nullable = false, updatable = false)
    private BigDecimal mrp;

    @Column(name = "unit_cost", nullable = false, updatable = false)
    private BigDecimal unitCost;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    protected StockJournalLine() {
    }

    public StockJournalLine(UUID tenantId, UUID journalId, String side, int lineNo, UUID itemId, UUID batchId,
            String batchNo, LocalDate expiryDate, BigDecimal mrp, BigDecimal unitCost, BigDecimal qty, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.journalId = journalId;
        this.side = side;
        this.lineNo = lineNo;
        this.itemId = itemId;
        this.batchId = batchId;
        this.batchNo = batchNo;
        this.expiryDate = expiryDate;
        this.mrp = mrp;
        this.unitCost = unitCost;
        this.qty = qty;
    }

    /** Made by the journal, not used up by it. */
    public boolean isMade() {
        return "IN".equals(side);
    }

    public UUID getJournalId() {
        return journalId;
    }

    public String getSide() {
        return side;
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

    public BigDecimal getMrp() {
        return mrp;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getQty() {
        return qty;
    }
}
