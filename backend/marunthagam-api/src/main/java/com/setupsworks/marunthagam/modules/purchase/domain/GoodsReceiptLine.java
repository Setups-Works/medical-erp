package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules.Quantities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One medicine and batch on a goods received note. Changing a draft note writes its lines anew. */
@Entity
@Table(name = "goods_receipt_line")
public class GoodsReceiptLine extends TenantScopedEntity {

    /** The batch printed on the packs. */
    public record Batch(String batchNo, LocalDate mfgDate, LocalDate expiryDate, BigDecimal mrp) {
    }

    /** A line as typed, every value already parsed and checked by {@link GoodsReceiptRules}. */
    public record Content(UUID itemId, Batch batch, Quantities quantities, String notes) {
    }

    @Column(name = "receipt_id", nullable = false, updatable = false)
    private UUID receiptId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(name = "batch_no", nullable = false, updatable = false)
    private String batchNo;

    @Column(name = "mfg_date", updatable = false)
    private LocalDate mfgDate;

    @Column(name = "expiry_date", nullable = false, updatable = false)
    private LocalDate expiryDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal mrp;

    @Column(name = "received_qty", nullable = false, updatable = false)
    private BigDecimal receivedQty;

    @Column(name = "free_qty", nullable = false, updatable = false)
    private BigDecimal freeQty;

    @Column(name = "short_qty", nullable = false, updatable = false)
    private BigDecimal shortQty;

    @Column(name = "excess_qty", nullable = false, updatable = false)
    private BigDecimal excessQty;

    @Column(name = "damaged_qty", nullable = false, updatable = false)
    private BigDecimal damagedQty;

    @Column(updatable = false)
    private String notes;

    protected GoodsReceiptLine() {
    }

    public GoodsReceiptLine(UUID tenantId, UUID receiptId, int lineNo, PurchaseItem item, Content content, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.receiptId = receiptId;
        this.lineNo = lineNo;
        this.item = item;
        this.batchNo = content.batch().batchNo();
        this.mfgDate = content.batch().mfgDate();
        this.expiryDate = content.batch().expiryDate();
        this.mrp = content.batch().mrp();
        this.receivedQty = content.quantities().received();
        this.freeQty = content.quantities().free();
        this.shortQty = content.quantities().shortQty();
        this.excessQty = content.quantities().excess();
        this.damagedQty = content.quantities().damaged();
        this.notes = content.notes();
    }

    public UUID getReceiptId() {
        return receiptId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getMfgDate() {
        return mfgDate;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public BigDecimal getMrp() {
        return mrp;
    }

    public BigDecimal getReceivedQty() {
        return receivedQty;
    }

    public BigDecimal getFreeQty() {
        return freeQty;
    }

    public BigDecimal getShortQty() {
        return shortQty;
    }

    public BigDecimal getExcessQty() {
        return excessQty;
    }

    public BigDecimal getDamagedQty() {
        return damagedQty;
    }

    public String getNotes() {
        return notes;
    }
}
