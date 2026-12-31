package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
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

/** Replacement goods that went out: the invoice they are on and the line they replace. */
@Entity
@Table(name = "replacement_supply")
public class ReplacementSupply extends TenantScopedEntity {

    @Column(name = "replacement_id", nullable = false, updatable = false)
    private UUID replacementId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "line_id", nullable = false, updatable = false)
    private ReplacementLine line;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SoldBill bill;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(name = "supplied_on", nullable = false, updatable = false)
    private LocalDate suppliedOn;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    protected ReplacementSupply() {
    }

    public ReplacementSupply(ReplacementLine line, SoldBill bill, BigDecimal qty, LocalDate suppliedOn, UUID by,
            Instant now) {
        super(line.getTenantId(), by, now);
        this.replacementId = line.getReplacement().getId();
        this.line = line;
        this.bill = bill;
        this.qty = qty;
        this.suppliedOn = suppliedOn;
        this.recordedBy = by;
    }

    public ReplacementLine getLine() {
        return line;
    }

    public SoldBill getBill() {
        return bill;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public LocalDate getSuppliedOn() {
        return suppliedOn;
    }
}
