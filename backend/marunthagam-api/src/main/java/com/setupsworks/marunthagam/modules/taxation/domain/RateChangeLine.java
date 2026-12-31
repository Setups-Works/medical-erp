package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One HSN code of a {@link RateChange}, with what it touched on the day it was applied. Written once. */
@Entity
@Table(name = "hsn_rate_change_line")
public class RateChangeLine extends TenantScopedEntity {

    @Column(name = "change_id", nullable = false, updatable = false)
    private UUID changeId;

    @Column(nullable = false, updatable = false)
    private String hsn;

    @Column(name = "old_hsn_tax_id", updatable = false)
    private UUID oldHsnTaxId;

    @Column(name = "old_rate", updatable = false, precision = 7, scale = 4)
    private BigDecimal oldRate;

    @Column(name = "old_cess", updatable = false, precision = 7, scale = 4)
    private BigDecimal oldCess;

    @Column(name = "new_hsn_tax_id", nullable = false, updatable = false)
    private UUID newHsnTaxId;

    @Column(name = "medicine_count", nullable = false, updatable = false)
    private int medicineCount;

    @Column(name = "batch_count", nullable = false, updatable = false)
    private int batchCount;

    @Column(name = "stock_qty", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal stockQty;

    @Column(name = "stock_value", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal stockValue;

    @Column(name = "open_order_count", nullable = false, updatable = false)
    private int openOrderCount;

    protected RateChangeLine() {
    }

    /** The medicines of the HSN, their stock on hand at cost and the purchase orders still open. */
    public record Impact(long medicines, long batches, BigDecimal stockQty, BigDecimal stockValue, long openOrders) {
    }

    /** {@code before}: the rate that was ended, null when the HSN had none. */
    public RateChangeLine(RateChange change, HsnTax before, HsnTax after, Impact impact, UUID by, Instant now) {
        super(change.getTenantId(), by, now);
        this.changeId = change.getId();
        this.hsn = after.getHsn();
        this.newHsnTaxId = after.getId();
        if (before != null) {
            this.oldHsnTaxId = before.getId();
            this.oldRate = before.getTaxRate().getRate();
            this.oldCess = before.getTaxRate().getCess();
        }
        this.medicineCount = Math.toIntExact(impact.medicines());
        this.batchCount = Math.toIntExact(impact.batches());
        this.stockQty = impact.stockQty();
        this.stockValue = impact.stockValue();
        this.openOrderCount = Math.toIntExact(impact.openOrders());
    }

    public String getHsn() {
        return hsn;
    }

    public BigDecimal getOldRate() {
        return oldRate;
    }

    public BigDecimal getOldCess() {
        return oldCess;
    }

    public int getMedicineCount() {
        return medicineCount;
    }

    public int getBatchCount() {
        return batchCount;
    }

    public BigDecimal getStockQty() {
        return stockQty;
    }

    public BigDecimal getStockValue() {
        return stockValue;
    }

    public int getOpenOrderCount() {
        return openOrderCount;
    }
}
