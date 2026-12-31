package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A line of a sales invoice as the returns read it: read only, the sales module owns the table. */
@Entity
@Immutable
@Table(name = "sales_line")
public class SoldLine {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "invoice_id")
    private UUID invoiceId;

    @Column(name = "line_no")
    private int lineNo;

    @Column(name = "item_id")
    private UUID itemId;

    @Column(name = "item_name")
    private String itemName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private ReturnBatch batch;

    @Column(name = "batch_no")
    private String batchNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    /** What was paid for; free quantity is not in it. */
    private BigDecimal qty;

    private BigDecimal rate;

    @Column(name = "gst_rate")
    private BigDecimal gstRate;

    private BigDecimal taxable;

    private BigDecimal cgst;

    private BigDecimal sgst;

    private BigDecimal igst;

    private BigDecimal cess;

    @Column(name = "line_total")
    private BigDecimal lineTotal;

    protected SoldLine() {
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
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

    public LocalDate getExpiryDate() {
        return expiryDate;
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

    public BigDecimal getCess() {
        return cess;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }
}
