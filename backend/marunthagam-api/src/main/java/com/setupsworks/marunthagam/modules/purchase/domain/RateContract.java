package com.setupsworks.marunthagam.modules.purchase.domain;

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

/** What a distributor agreed for one medicine between two dates (PTY-14). */
@Entity
@Table(name = "supplier_rate_contract")
public class RateContract extends TenantScopedEntity {

    /** The agreed terms; everything but the discount and the start date may be left open. */
    public record Terms(BigDecimal agreedRate, BigDecimal discountPct, BigDecimal schemeBuy, BigDecimal schemeFree,
            Integer creditDays, LocalDate validFrom, LocalDate validTo, String notes) {
    }

    @Column(name = "party_id", nullable = false)
    private UUID supplierId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private PurchaseItem item;

    @Column(name = "agreed_rate")
    private BigDecimal agreedRate;

    @Column(name = "discount_pct", nullable = false)
    private BigDecimal discountPct;

    @Column(name = "scheme_buy")
    private BigDecimal schemeBuy;

    @Column(name = "scheme_free")
    private BigDecimal schemeFree;

    @Column(name = "credit_days")
    private Integer creditDays;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    private String notes;

    protected RateContract() {
    }

    public RateContract(UUID tenantId, UUID supplierId, PurchaseItem item, Terms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        this.supplierId = supplierId;
        this.item = item;
        set(terms);
    }

    public void change(Terms terms, UUID by, Instant now) {
        set(terms);
        touched(by, now);
    }

    private void set(Terms terms) {
        this.agreedRate = terms.agreedRate();
        this.discountPct = terms.discountPct();
        this.schemeBuy = terms.schemeBuy();
        this.schemeFree = terms.schemeFree();
        this.creditDays = terms.creditDays();
        this.validFrom = terms.validFrom();
        this.validTo = terms.validTo();
        this.notes = terms.notes();
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public PurchaseItem getItem() {
        return item;
    }

    public BigDecimal getAgreedRate() {
        return agreedRate;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public BigDecimal getSchemeBuy() {
        return schemeBuy;
    }

    public BigDecimal getSchemeFree() {
        return schemeFree;
    }

    public Integer getCreditDays() {
        return creditDays;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public String getNotes() {
        return notes;
    }
}
