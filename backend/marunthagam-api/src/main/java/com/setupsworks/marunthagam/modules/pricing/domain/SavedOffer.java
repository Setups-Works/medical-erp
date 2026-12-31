package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An offer as it is kept (CRM-05, PRC-15); {@link OfferRules.Offer} is what the arithmetic works with. What it is for is in
 * {@link SavedOfferTarget}. The kind is fixed. Never deleted, only switched off.
 */
@Entity
@Table(name = "offer")
public class SavedOffer extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private OfferRules.Kind kind;

    @Column(name = "branch_id")
    private UUID branchId;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(nullable = false)
    private int priority;

    @Column(nullable = false)
    private boolean combinable;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OfferRules.Benefit benefit;

    @Column(name = "benefit_value", nullable = false, precision = 18, scale = 4)
    private BigDecimal benefitValue;

    @Column(name = "max_discount", precision = 18, scale = 4)
    private BigDecimal maxDiscount;

    @Column(name = "min_bill", precision = 18, scale = 4)
    private BigDecimal minBill;

    @Column(name = "min_qty")
    private Integer minQty;

    @Column(name = "buy_qty")
    private Integer buyQty;

    @Column(name = "get_qty")
    private Integer getQty;

    @Column(name = "near_expiry_days")
    private Integer nearExpiryDays;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    /** Bit 0 = Monday ... bit 6 = Sunday. */
    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(nullable = false)
    private int weekdays;

    @Column(name = "from_time")
    private LocalTime fromTime;

    @Column(name = "to_time")
    private LocalTime toTime;

    @Column(name = "segment_id")
    private UUID segmentId;

    @Column(name = "spend_days")
    private Integer spendDays;

    @Column(name = "spend_min", precision = 18, scale = 4)
    private BigDecimal spendMin;

    @Column(name = "coupon_code")
    private String couponCode;

    @Column(name = "max_uses")
    private Integer maxUses;

    @Column(name = "max_uses_per_customer")
    private Integer maxUsesPerCustomer;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected SavedOffer() {
    }

    /** The id is the offer's own: the screen chooses it. */
    public SavedOffer(UUID tenantId, OfferRules.Offer offer, UUID by, Instant now) {
        super(offer.id(), tenantId, by, now);
        this.kind = offer.kind();
        set(offer);
    }

    /** It always raises the version, also when only what the offer is for changed. */
    public void change(OfferRules.Offer offer, UUID by, Instant now) {
        set(offer);
        touched(by, now);
    }

    private void set(OfferRules.Offer o) {
        this.name = o.name();
        this.branchId = o.branchId();
        this.priority = o.priority();
        this.combinable = o.combinable();
        this.benefit = o.benefit();
        this.benefitValue = o.value();
        this.maxDiscount = o.maxDiscount();
        this.minBill = o.minBill();
        this.minQty = o.minQty();
        this.buyQty = o.buyQty();
        this.getQty = o.getQty();
        this.nearExpiryDays = o.nearExpiryDays();
        this.validFrom = o.validFrom();
        this.validTo = o.validTo();
        this.weekdays = o.weekdays();
        this.fromTime = o.fromTime();
        this.toTime = o.toTime();
        this.segmentId = o.segmentId();
        this.spendDays = o.spendDays();
        this.spendMin = o.spendMin();
        this.couponCode = o.couponCode();
        this.maxUses = o.maxUses();
        this.maxUsesPerCustomer = o.maxUsesPerCustomer();
        this.active = o.active();
    }

    public OfferRules.Offer offer(List<OfferRules.Target> targets) {
        return new OfferRules.Offer(getId(), name, kind, branchId, priority, combinable, benefit, benefitValue, maxDiscount, minBill, minQty, buyQty, getQty, nearExpiryDays, validFrom, validTo, weekdays, fromTime, toTime, segmentId, spendDays, spendMin, couponCode, maxUses, maxUsesPerCustomer, active, targets);
    }
}
