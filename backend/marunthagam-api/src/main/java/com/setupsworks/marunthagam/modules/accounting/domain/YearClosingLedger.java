package com.setupsworks.marunthagam.modules.accounting.domain;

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

import org.hibernate.annotations.Immutable;

/** One ledger as a year closing found it; signed figures are Dr positive. */
@Entity
@Immutable
@Table(name = "fy_closing_ledger")
public class YearClosingLedger {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "closing_id", nullable = false)
    private YearClosing closing;

    @Column(name = "ledger_id", nullable = false)
    private UUID ledgerId;

    @Column(name = "ledger_name", nullable = false)
    private String name;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "balance", nullable = false)
    private BigDecimal balance;

    @Column(name = "year_movement", nullable = false)
    private BigDecimal movement;

    protected YearClosingLedger() {
    }

    YearClosingLedger(YearClosing closing, UUID ledgerId, String name, String kind, BigDecimal balance, BigDecimal movement) {
        this.id = Uuids.v7();
        this.tenantId = closing.getTenantId();
        this.closing = closing;
        this.ledgerId = ledgerId;
        this.name = name;
        this.kind = kind;
        this.balance = balance;
        this.movement = movement;
    }

    public UUID getLedgerId() {
        return ledgerId;
    }

    public String getName() {
        return name;
    }

    public String getKind() {
        return kind;
    }

    public BigDecimal getBalance() {
        return balance;
    }

    public BigDecimal getMovement() {
        return movement;
    }
}
