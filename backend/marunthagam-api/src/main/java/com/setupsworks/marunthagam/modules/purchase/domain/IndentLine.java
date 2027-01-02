package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** A medicine an outlet asked for. Head office handles a line once, in one way: {@link Fulfilment}. */
@Entity
@Table(name = "indent_line")
public class IndentLine implements Persistable<UUID> {

    /** Put on a supplier order, sent from a warehouse branch, or declined. */
    public enum Fulfilment {
        PURCHASE, TRANSFER, DECLINED
    }

    /** A line as typed, already checked. */
    public record Content(UUID itemId, BigDecimal qty) {
    }

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "indent_id", nullable = false, updatable = false)
    private UUID indentId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Enumerated(EnumType.STRING)
    private Fulfilment fulfilment;

    @Column(name = "qty_fulfilled")
    private BigDecimal qtyFulfilled;

    @Column(name = "purchase_order_id")
    private UUID purchaseOrderId;

    @Column(name = "stock_transfer_id")
    private UUID stockTransferId;

    @Column(name = "declined_reason")
    private String declinedReason;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column(name = "handled_by")
    private UUID handledBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** True until the row is saved: the table has no version column to tell it by. */
    @Transient
    private boolean fresh;

    protected IndentLine() {
    }

    public IndentLine(UUID tenantId, UUID indentId, int lineNo, PurchaseItem item, BigDecimal qty, UUID by,
            Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.indentId = indentId;
        this.lineNo = lineNo;
        this.item = item;
        this.qty = qty;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
        this.fresh = true;
    }

    public void order(UUID purchaseOrder, UUID by, Instant now) {
        handle(Fulfilment.PURCHASE, qty, by, now);
        this.purchaseOrderId = purchaseOrder;
    }

    public void send(BigDecimal sent, UUID stockTransfer, UUID by, Instant now) {
        handle(Fulfilment.TRANSFER, sent, by, now);
        this.stockTransferId = stockTransfer;
    }

    public void decline(String reason, UUID by, Instant now) {
        handle(Fulfilment.DECLINED, null, by, now);
        this.declinedReason = reason;
    }

    private void handle(Fulfilment how, BigDecimal fulfilled, UUID by, Instant now) {
        if (fulfilment != null) {
            throw new IllegalStateException("an indent line is handled once");
        }
        this.fulfilment = how;
        this.qtyFulfilled = fulfilled;
        this.handledAt = now;
        this.handledBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    @PostPersist
    void saved() {
        this.fresh = false;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getIndentId() {
        return indentId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public Fulfilment getFulfilment() {
        return fulfilment;
    }

    public BigDecimal getQtyFulfilled() {
        return qtyFulfilled;
    }

    public UUID getPurchaseOrderId() {
        return purchaseOrderId;
    }

    public UUID getStockTransferId() {
        return stockTransferId;
    }

    public String getDeclinedReason() {
        return declinedReason;
    }
}
