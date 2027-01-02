package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.EnumType;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A medicine a branch ran short of and wants ordered (MKT-01). A branch has one open entry per medicine. */
@Entity
@Table(name = "short_book_entry")
public class ShortBookEntry extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(updatable = false)
    private BigDecimal qty;

    @Column(updatable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ShortBookStatus status = ShortBookStatus.OPEN;

    @Column(name = "purchase_order_id")
    private UUID purchaseOrderId;

    protected ShortBookEntry() {
    }

    public ShortBookEntry(UUID tenantId, UUID branchId, PurchaseItem item, BigDecimal qty, String note, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.item = item;
        this.qty = qty;
        this.note = note;
    }

    /** {@code purchaseOrder}: the order made for it, when the person named one. */
    public void ordered(UUID purchaseOrder, UUID by, Instant now) {
        this.status = ShortBookStatus.ORDERED;
        this.purchaseOrderId = purchaseOrder;
        touched(by, now);
    }

    /** No longer wanted. */
    public void close(UUID by, Instant now) {
        this.status = ShortBookStatus.CLOSED;
        touched(by, now);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public String getNote() {
        return note;
    }

    public ShortBookStatus getStatus() {
        return status;
    }

    public UUID getPurchaseOrderId() {
        return purchaseOrderId;
    }
}
