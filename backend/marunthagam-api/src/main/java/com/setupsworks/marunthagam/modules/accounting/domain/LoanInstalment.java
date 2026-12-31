package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One instalment of a loan, paid. */
@Entity
@Table(name = "loan_instalment")
public class LoanInstalment extends TenantScopedEntity {

    @Column(name = "loan_id", nullable = false, updatable = false)
    private UUID loanId;

    @Column(name = "number", nullable = false, updatable = false)
    private int number;

    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    @Column(name = "principal", nullable = false, updatable = false)
    private BigDecimal principal;

    @Column(name = "interest", nullable = false, updatable = false)
    private BigDecimal interest;

    protected LoanInstalment() {
    }

    public LoanInstalment(UUID tenantId, UUID loanId, int number, LocalDate paidOn, BigDecimal principal,
            BigDecimal interest, UUID by, Instant now) {
        super(tenantId, by, now);
        this.loanId = loanId;
        this.number = number;
        this.paidOn = paidOn;
        this.principal = principal;
        this.interest = interest;
    }

    public UUID getLoanId() {
        return loanId;
    }

    public int getNumber() {
        return number;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }

    public BigDecimal getPrincipal() {
        return principal;
    }

    public BigDecimal getInterest() {
        return interest;
    }
}
