package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One sold line, or one batch, that came back, and what a pharmacist decided about it. */
@Entity
@Table(name = "sales_return_line")
public class SalesReturnLine extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_id", nullable = false, updatable = false)
    private SalesReturn salesReturn;

    /** The branch of the return, which the database checks against the batch. */
    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "line_no", nullable = false)
    private int lineNo;

    /** Null when the goods came back without the bill. */
    @Column(name = "sales_line_id", updatable = false)
    private UUID salesLineId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id", updatable = false)
    private ReturnBatch batch;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(nullable = false)
    private BigDecimal qty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(name = "gst_rate", nullable = false, updatable = false)
    private BigDecimal gstRate;

    @Column(nullable = false)
    private BigDecimal taxable;

    @Column(nullable = false)
    private BigDecimal cgst;

    @Column(nullable = false)
    private BigDecimal sgst;

    @Column(nullable = false)
    private BigDecimal igst;

    @Column(name = "line_total", nullable = false)
    private BigDecimal lineTotal;

    @Enumerated(EnumType.STRING)
    @Column(name = "restock_state", nullable = false)
    private SalesReturnRules.RestockState restockState;

    @Enumerated(EnumType.STRING)
    @Column(name = "inspection_result")
    private ReturnInspectionResult inspectionResult;

    @Column(name = "inspected_at")
    private Instant inspectedAt;

    @Column(name = "inspected_by")
    private UUID inspectedBy;

    @Column(name = "inspection_note")
    private String inspectionNote;

    protected SalesReturnLine() {
    }

    /** The decision and the restock mark that goes with it. No stock moves. */
    public void inspect(ReturnInspectionResult result, String note, UUID by, Instant now) {
        touched(by, now);
        this.inspectionResult = result;
        this.restockState = result.restockState();
        this.inspectionNote = note;
        this.inspectedAt = getUpdatedAt();
        this.inspectedBy = by;
    }

    public SalesReturn getSalesReturn() {
        return salesReturn;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getSalesLineId() {
        return salesLineId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public ReturnBatch getBatch() {
        return batch;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getGstRate() {
        return gstRate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getCgst() {
        return cgst;
    }

    public BigDecimal getSgst() {
        return sgst;
    }

    public BigDecimal getIgst() {
        return igst;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }

    public SalesReturnRules.RestockState getRestockState() {
        return restockState;
    }

    public ReturnInspectionResult getInspectionResult() {
        return inspectionResult;
    }

    public Instant getInspectedAt() {
        return inspectedAt;
    }

    public UUID getInspectedBy() {
        return inspectedBy;
    }

    public String getInspectionNote() {
        return inspectionNote;
    }
}
