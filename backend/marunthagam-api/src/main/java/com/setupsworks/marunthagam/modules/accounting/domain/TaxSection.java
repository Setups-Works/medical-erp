package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A TDS or TCS section and the business's rate for it from a date (ACX-06). */
@Entity
@Table(name = "tax_section")
public class TaxSection extends TenantScopedEntity {

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "name", nullable = false, updatable = false)
    private String name;

    @Column(name = "rate_pct", nullable = false, updatable = false)
    private BigDecimal ratePct;

    @Column(name = "threshold", nullable = false, updatable = false)
    private BigDecimal threshold;

    @Column(name = "effective_from", nullable = false, updatable = false)
    private LocalDate effectiveFrom;

    protected TaxSection() {
    }

    public TaxSection(UUID id, UUID tenantId, String kind, String code, String name, BigDecimal ratePct,
            BigDecimal threshold, LocalDate effectiveFrom, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.kind = kind;
        this.code = code;
        this.name = name;
        this.ratePct = ratePct;
        this.threshold = threshold;
        this.effectiveFrom = effectiveFrom;
    }

    public String getKind() {
        return kind;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getRatePct() {
        return ratePct;
    }

    public BigDecimal getThreshold() {
        return threshold;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}
