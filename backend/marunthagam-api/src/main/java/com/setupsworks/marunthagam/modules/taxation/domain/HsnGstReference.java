package com.setupsworks.marunthagam.modules.taxation.domain;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** The GST of a pharmacy HSN code from the GST Council's list; the same for every business, never written here. */
@Entity
@Immutable
@IdClass(HsnGstReference.Key.class)
@Table(name = "hsn_gst_reference")
public class HsnGstReference {

    public record Key(String hsn, String appliesTo, LocalDate effectiveFrom) implements Serializable {
    }

    @Id
    private String hsn;

    @Id
    @Column(name = "applies_to")
    private String appliesTo;

    @Id
    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(precision = 7, scale = 4)
    private BigDecimal rate;

    @Column(name = "sort_order")
    private int sortOrder;

    protected HsnGstReference() {
    }

    public String getHsn() {
        return hsn;
    }

    public String getAppliesTo() {
        return appliesTo;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public BigDecimal getRate() {
        return rate;
    }
}
