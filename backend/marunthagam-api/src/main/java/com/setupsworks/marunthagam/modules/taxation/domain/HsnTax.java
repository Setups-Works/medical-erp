package com.setupsworks.marunthagam.modules.taxation.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Which {@link TaxRate} an HSN code has, and from when (GST-09). Never edited or deleted, only ended. */
@Entity
@Table(name = "hsn_tax")
public class HsnTax extends TenantScopedEntity {

    @Column(nullable = false, updatable = false)
    private String hsn;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tax_rate_id", nullable = false, updatable = false)
    private TaxRate taxRate;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    protected HsnTax() {
    }

    public HsnTax(TaxRate taxRate, String hsn, LocalDate validFrom, LocalDate validTo, UUID by, Instant now) {
        super(taxRate.getTenantId(), by, now);
        this.taxRate = taxRate;
        this.hsn = hsn;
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

    public String getHsn() {
        return hsn;
    }

    public TaxRate getTaxRate() {
        return taxRate;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }
}
