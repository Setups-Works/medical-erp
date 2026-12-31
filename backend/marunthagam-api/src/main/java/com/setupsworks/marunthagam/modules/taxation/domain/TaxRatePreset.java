package com.setupsworks.marunthagam.modules.taxation.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A common pharmacy rate that fills the add form; the same for every business, never written here. */
@Entity
@Immutable
@Table(name = "tax_rate_preset")
public class TaxRatePreset {

    @Id
    private String code;

    private String label;

    private String note;

    @Column(precision = 7, scale = 4)
    private BigDecimal rate;

    @Column(precision = 7, scale = 4)
    private BigDecimal cess;

    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "source_url")
    private String sourceUrl;

    @Column(name = "sort_order")
    private int sortOrder;

    protected TaxRatePreset() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getNote() {
        return note;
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

    public String getSourceUrl() {
        return sourceUrl;
    }
}
