package com.setupsworks.marunthagam.modules.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One batch on a stock transfer, with the prices it had at the sending branch. */
@Entity
@Table(name = "stock_transfer_line")
public class StockTransferLine extends CreatedRow {

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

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

    @Column(name = "ptr", updatable = false)
    private BigDecimal ptr;

    @Column(name = "pts", updatable = false)
    private BigDecimal pts;

    @Column(name = "selling_rate", updatable = false)
    private BigDecimal sellingRate;

    @Column(name = "purchase_rate", nullable = false, updatable = false)
    private BigDecimal purchaseRate;

    @Column(name = "landed_cost", nullable = false, updatable = false)
    private BigDecimal landedCost;

    @Column(name = "qty", nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "received_batch_id")
    private UUID receivedBatchId;

    protected StockTransferLine() {
    }

    public StockTransferLine(UUID tenantId, UUID transferId, int lineNo, UUID itemId, UUID batchId, String batchNo,
            LocalDate expiryDate, BigDecimal mrp, BigDecimal ptr, BigDecimal pts, BigDecimal sellingRate,
            BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty, UUID by, Instant now) {
        super(tenantId, by, now);
        this.transferId = transferId;
        this.lineNo = lineNo;
        this.itemId = itemId;
        this.batchId = batchId;
        this.batchNo = batchNo;
        this.expiryDate = expiryDate;
        this.mrp = mrp;
        this.ptr = ptr;
        this.pts = pts;
        this.sellingRate = sellingRate;
        this.purchaseRate = purchaseRate;
        this.landedCost = landedCost;
        this.qty = qty;
    }

    /** The receiving branch's own batch that took the stock. */
    public void receivedAs(UUID batchId) {
        this.receivedBatchId = batchId;
    }

    public UUID getTransferId() {
        return transferId;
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

    public BigDecimal getPtr() {
        return ptr;
    }

    public BigDecimal getPts() {
        return pts;
    }

    public BigDecimal getSellingRate() {
        return sellingRate;
    }

    public BigDecimal getPurchaseRate() {
        return purchaseRate;
    }

    public BigDecimal getLandedCost() {
        return landedCost;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public UUID getReceivedBatchId() {
        return receivedBatchId;
    }
}
