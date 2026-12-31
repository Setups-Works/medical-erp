package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A group of customers with the discount and credit terms they get by default (PTY-12). Never deleted, only switched off. */
@Entity
@Table(name = "party_group")
public class CustomerGroup extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "discount_pct", precision = 5, scale = 2)
    private BigDecimal discountPct;

    @Column(name = "max_discount_pct", precision = 5, scale = 2)
    private BigDecimal maxDiscountPct;

    @Column(name = "credit_limit", precision = 18, scale = 4)
    private BigDecimal creditLimit;

    @Column(name = "credit_days")
    private Integer creditDays;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "group_type")
    private String groupType;

    /** A price list of the pricing module. */
    @Column(name = "price_list_id")
    private UUID priceListId;

    protected CustomerGroup() {
    }

    public CustomerGroup(UUID tenantId, GroupTerms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        set(terms);
    }

    /** The whole set of values; it always raises the version. */
    public void change(GroupTerms terms, UUID by, Instant now) {
        set(terms);
        touched(by, now);
    }

    private void set(GroupTerms t) {
        this.name = t.name();
        this.discountPct = t.discountPct();
        this.maxDiscountPct = t.maxDiscountPct();
        this.creditLimit = t.creditLimit();
        this.creditDays = t.creditDays();
        this.active = t.active();
        this.groupType = t.groupType();
        this.priceListId = t.priceListId();
    }

    public String getName() {
        return name;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public BigDecimal getMaxDiscountPct() {
        return maxDiscountPct;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public Integer getCreditDays() {
        return creditDays;
    }

    public boolean isActive() {
        return active;
    }

    public String getGroupType() {
        return groupType;
    }

    public UUID getPriceListId() {
        return priceListId;
    }
}
