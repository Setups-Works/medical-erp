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

/** What came in by one payment mode during a closed shift. */
@Entity
@Table(name = "cash_shift_tender")
public class CashShiftTender {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shift_id", nullable = false, updatable = false)
    private CashShift shift;

    @Column(nullable = false, updatable = false)
    private String tender;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected CashShiftTender() {
    }

    CashShiftTender(CashShift shift, String tender, BigDecimal amount) {
        this.id = Uuids.v7();
        this.tenantId = shift.getTenantId();
        this.shift = shift;
        this.tender = tender;
        this.amount = amount;
    }

    public String getTender() {
        return tender;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
