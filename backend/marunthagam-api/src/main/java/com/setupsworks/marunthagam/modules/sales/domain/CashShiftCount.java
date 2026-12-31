package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Notes or coins of one denomination counted when a shift was closed. */
@Entity
@Table(name = "cash_shift_count")
public class CashShiftCount {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shift_id", nullable = false, updatable = false)
    private CashShift shift;

    @Column(nullable = false, updatable = false)
    private int denomination;

    @Column(name = "notes_count", nullable = false, updatable = false)
    private int notes;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected CashShiftCount() {
    }

    CashShiftCount(CashShift shift, CashShift.Count c) {
        this.id = Uuids.v7();
        this.tenantId = shift.getTenantId();
        this.shift = shift;
        this.denomination = c.denomination();
        this.notes = c.notes();
        this.amount = c.amount();
    }

    public int getDenomination() {
        return denomination;
    }

    public int getNotes() {
        return notes;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
