package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A discount on one manufacturer's medicines between dates (PRC-11), for every customer or for those on one price list.
 * The manufacturer and the list are fixed. Never deleted, only switched off.
 */
@Entity
@Table(name = "company_discount_rule")
public class CompanyDiscount extends TenantScopedEntity {

    @Column(name = "manufacturer_id", nullable = false, updatable = false)
    private UUID manufacturerId;

    /** Null: for every customer. */
    @Column(name = "price_list_id", updatable = false)
    private UUID priceListId;

    @Column(name = "discount_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPct;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected CompanyDiscount() {
    }

    public CompanyDiscount(UUID tenantId, UUID manufacturerId, UUID priceListId, BigDecimal discountPct, LocalDate validFrom,
            LocalDate validTo, UUID by, Instant now) {
        super(tenantId, by, now);
        this.manufacturerId = manufacturerId;
        this.priceListId = priceListId;
        this.discountPct = discountPct;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.active = true;
    }

    /** It always raises the version. */
    public void change(BigDecimal discountPct, LocalDate validFrom, LocalDate validTo, boolean active, UUID by, Instant now) {
        this.discountPct = discountPct;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.active = active;
        touched(by, now);
    }

    public boolean runsOn(LocalDate day) {
        return !validFrom.isAfter(day) && (validTo == null || !validTo.isBefore(day));
    }

    public UUID getManufacturerId() {
        return manufacturerId;
    }

    public UUID getPriceListId() {
        return priceListId;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public boolean isActive() {
        return active;
    }
}
