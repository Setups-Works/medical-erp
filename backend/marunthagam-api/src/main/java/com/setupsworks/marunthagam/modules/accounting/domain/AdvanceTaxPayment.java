package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Advance tax a taxpayer paid to the government. It posts no voucher. */
@Entity
@Table(name = "advance_tax_payment")
public class AdvanceTaxPayment extends TenantScopedEntity {

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "pan", nullable = false, updatable = false, length = 10)
    private String pan;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "tax_year", nullable = false, updatable = false)
    private int taxYear;

    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    @Column(name = "amount", nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "challan_no", updatable = false)
    private String challanNo;

    protected AdvanceTaxPayment() {
    }

    public AdvanceTaxPayment(UUID id, UUID tenantId, String pan, int taxYear, LocalDate paidOn, BigDecimal amount,
            String challanNo, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.pan = pan;
        this.taxYear = taxYear;
        this.paidOn = paidOn;
        this.amount = amount;
        this.challanNo = challanNo;
    }

    public boolean sameAs(AdvanceTaxPayment other) {
        return pan.equals(other.pan) && taxYear == other.taxYear && paidOn.equals(other.paidOn)
                && amount.compareTo(other.amount) == 0 && Objects.equals(challanNo, other.challanNo);
    }

    public String getPan() {
        return pan;
    }

    public int getTaxYear() {
        return taxYear;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getChallanNo() {
        return challanNo;
    }
}
