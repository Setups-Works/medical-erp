package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A taxpayer's own estimate of the income tax of a tax year (ACX-10). */
@Entity
@Table(name = "advance_tax_plan")
public class AdvanceTaxPlan extends TenantScopedEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "pan", nullable = false, updatable = false, length = 10)
    private String pan;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "tax_year", nullable = false, updatable = false)
    private int taxYear;

    @Column(name = "scheme", nullable = false)
    private String scheme;

    @Column(name = "estimated_tax", nullable = false)
    private BigDecimal estimatedTax;

    @Column(name = "tax_deducted", nullable = false)
    private BigDecimal taxDeducted;

    protected AdvanceTaxPlan() {
    }

    public AdvanceTaxPlan(UUID tenantId, String pan, int taxYear, String scheme, BigDecimal estimatedTax,
            BigDecimal taxDeducted, UUID by, Instant now) {
        super(tenantId, by, now);
        this.pan = pan;
        this.taxYear = taxYear;
        this.scheme = scheme;
        this.estimatedTax = estimatedTax;
        this.taxDeducted = taxDeducted;
    }

    public void estimate(String scheme, BigDecimal estimatedTax, BigDecimal taxDeducted, UUID by, Instant now) {
        this.scheme = scheme;
        this.estimatedTax = estimatedTax;
        this.taxDeducted = taxDeducted;
        touched(by, now);
    }

    public String getPan() {
        return pan;
    }

    public int getTaxYear() {
        return taxYear;
    }

    public String getScheme() {
        return scheme;
    }

    public BigDecimal getEstimatedTax() {
        return estimatedTax;
    }

    public BigDecimal getTaxDeducted() {
        return taxDeducted;
    }
}
