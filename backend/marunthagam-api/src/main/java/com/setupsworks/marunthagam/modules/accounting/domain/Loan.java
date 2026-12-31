package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A loan the business took, repaid in equal monthly instalments (ACX-05). */
@Entity
@Table(name = "loan")
public class Loan extends TenantScopedEntity {

    @Column(name = "lender", nullable = false, updatable = false)
    private String lender;

    @Column(name = "loan_date", nullable = false, updatable = false)
    private LocalDate loanDate;

    @Column(name = "principal", nullable = false, updatable = false)
    private BigDecimal principal;

    @Column(name = "annual_rate_pct", nullable = false, updatable = false)
    private BigDecimal annualRatePct;

    @Column(name = "months", nullable = false, updatable = false)
    private int months;

    @Column(name = "secured", nullable = false, updatable = false)
    private boolean secured;

    @Column(name = "account", nullable = false, updatable = false)
    private String account;

    protected Loan() {
    }

    public Loan(UUID id, UUID tenantId, String lender, LocalDate loanDate, BigDecimal principal,
            BigDecimal annualRatePct, int months, boolean secured, String account, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.lender = lender;
        this.loanDate = loanDate;
        this.principal = principal;
        this.annualRatePct = annualRatePct;
        this.months = months;
        this.secured = secured;
        this.account = account;
    }

    public String getLender() {
        return lender;
    }

    public LocalDate getLoanDate() {
        return loanDate;
    }

    public BigDecimal getPrincipal() {
        return principal;
    }

    public BigDecimal getAnnualRatePct() {
        return annualRatePct;
    }

    public int getMonths() {
        return months;
    }

    public boolean isSecured() {
        return secured;
    }

    public String getAccount() {
        return account;
    }
}
