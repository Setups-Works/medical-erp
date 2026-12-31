package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What the law asks of the tax years that start on or after a date. Reference data: the same for every business. */
@Entity
@Immutable
@Table(name = "advance_tax_rule")
public class AdvanceTaxRule {

    @Id
    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "year_start_month", nullable = false)
    private int yearStartMonth;

    @Column(name = "minimum_tax", nullable = false)
    private BigDecimal minimumTax;

    @Column(nullable = false)
    private String law;

    protected AdvanceTaxRule() {
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public int getYearStartMonth() {
        return yearStartMonth;
    }

    public BigDecimal getMinimumTax() {
        return minimumTax;
    }

    public String getLaw() {
        return law;
    }
}
