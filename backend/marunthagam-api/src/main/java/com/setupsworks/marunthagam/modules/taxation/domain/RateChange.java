package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A change of the GST rate of several HSN codes from one day (GST-15). Written once with its {@link RateChangeLine}s; the rate is kept as it was applied. */
@Entity
@Table(name = "hsn_rate_change")
public class RateChange extends TenantScopedEntity {

    @Column(name = "effective_from", nullable = false, updatable = false)
    private LocalDate effectiveFrom;

    @Column(name = "tax_rate_id", nullable = false, updatable = false)
    private UUID taxRateId;

    @Column(nullable = false, updatable = false, precision = 7, scale = 4)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false, precision = 7, scale = 4)
    private BigDecimal cess;

    @Column(name = "hsn_count", nullable = false, updatable = false)
    private int hsnCount;

    @Column(updatable = false)
    private String notes;

    protected RateChange() {
    }

    public RateChange(TaxRate taxRate, LocalDate effectiveFrom, int hsnCount, String notes, UUID by, Instant now) {
        super(taxRate.getTenantId(), by, now);
        this.effectiveFrom = effectiveFrom;
        this.taxRateId = taxRate.getId();
        this.rate = taxRate.getRate();
        this.cess = taxRate.getCess();
        this.hsnCount = hsnCount;
        this.notes = notes;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public UUID getTaxRateId() {
        return taxRateId;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getCess() {
        return cess;
    }

    public int getHsnCount() {
        return hsnCount;
    }

    public String getNotes() {
        return notes;
    }
}
