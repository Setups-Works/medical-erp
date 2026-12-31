package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** One medicine and batch on a {@link TransferInvoice}. Written once. */
@Entity
@Table(name = "transfer_invoice_line")
public class TransferInvoiceLine implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "item_name", nullable = false, updatable = false)
    private String itemName;

    @Column(nullable = false, updatable = false)
    private String hsn;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", nullable = false, updatable = false)
    private LocalDate expiry;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal qty;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal taxable;

    @Column(name = "gst_rate", nullable = false, updatable = false, precision = 7, scale = 3)
    private BigDecimal gstRate;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal cgst;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal sgst;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal igst;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected TransferInvoiceLine() {
    }

    /** What was sent; {@code hsn} is the medicine's own on the day. */
    public record Goods(int lineNo, UUID itemId, String itemName, String hsn, String batchNo, LocalDate expiry,
            BigDecimal qty, BigDecimal rate) {
    }

    public TransferInvoiceLine(TransferInvoice invoice, Goods goods, BigDecimal gstRate, TransferTax tax) {
        this.id = Uuids.v7();
        this.tenantId = invoice.getTenantId();
        this.invoiceId = invoice.getId();
        this.lineNo = goods.lineNo();
        this.itemId = goods.itemId();
        this.itemName = goods.itemName();
        this.hsn = goods.hsn();
        this.batchNo = goods.batchNo();
        this.expiry = goods.expiry();
        this.qty = goods.qty();
        this.rate = goods.rate();
        this.taxable = tax.taxable();
        this.gstRate = gstRate;
        this.cgst = tax.cgst();
        this.sgst = tax.sgst();
        this.igst = tax.igst();
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public int getLineNo() {
        return lineNo;
    }

    public String getItemName() {
        return itemName;
    }

    public String getHsn() {
        return hsn;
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

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getTaxable() {
        return taxable;
    }

    public BigDecimal getGstRate() {
        return gstRate;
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
}
