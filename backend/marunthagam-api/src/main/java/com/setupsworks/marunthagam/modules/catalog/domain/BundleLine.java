package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;

/** One medicine of a {@link Bundle} and how many go into it. Never changed: the bundle replaces its whole list. */
@Embeddable
public class BundleLine {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    /** 1, 2, 3 ... in the order the person listed them. */
    @Column(name = "line_no", nullable = false)
    private int lineNo;

    @Column(nullable = false, precision = 14, scale = BundleRules.QTY_SCALE)
    private BigDecimal qty;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected BundleLine() {
    }

    /** More than 4 decimals are refused, never rounded away. */
    public BundleLine(Item item, int lineNo, BigDecimal qty, UUID by, Instant now) {
        this.item = item;
        this.tenantId = item.getTenantId();
        this.lineNo = lineNo;
        this.qty = qty.setScale(BundleRules.QTY_SCALE);
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        this.updatedAt = createdAt;
        this.updatedBy = by;
    }

    public Item getItem() {
        return item;
    }

    public BigDecimal getQty() {
        return qty;
    }
}
