package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One of the business's own GST rates and the dates it applies (GST-09). Never edited or deleted, only ended. */
@Entity
@Table(name = "tax_rate")
public class TaxRate extends TenantScopedEntity {

    @Column(nullable = false, updatable = false, precision = 7, scale = 4)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false, precision = 7, scale = 4)
    private BigDecimal cess;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    protected TaxRate() {
    }

    public TaxRate(UUID tenantId, BigDecimal rate, BigDecimal cess, LocalDate validFrom, LocalDate validTo, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.rate = rate;
        this.cess = cess;
        this.validFrom = validFrom;
        this.validTo = validTo;
    }

    /** Only the end date of a saved one ever changes. */
    public void endOn(LocalDate day, UUID by, Instant now) {
        this.validTo = day;
        touched(by, now);
    }

    public boolean covers(LocalDate day) {
        return TaxRules.covers(validFrom, validTo, day);
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getCess() {
        return cess;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }
}
