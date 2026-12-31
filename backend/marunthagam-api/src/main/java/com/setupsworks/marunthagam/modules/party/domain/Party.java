package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A supplier, customer, retailer or doctor. Only the columns of the resources already moved to the JPA flow are mapped;
 * {@code @DynamicUpdate} writes just what changed, so the columns other classes still write by SQL are left alone.
 * Every {@code change...} raises the version, also when the values stay the same.
 */
@Entity
@DynamicUpdate
@Table(name = "party")
public class Party extends TenantScopedEntity {

    /** They owe us / we owe them. */
    public static final String DEBIT = "DR";
    public static final String CREDIT = "CR";

    @Enumerated(EnumType.STRING)
    @Column(name = "party_type", nullable = false, updatable = false)
    private PartyType type;

    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Set once the party was merged into another; it stays readable and can't change any more. */
    @Column(name = "merged_into_id")
    private UUID mergedIntoId;

    /** Customers and retailers only. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_group_id")
    private CustomerGroup group;

    /** Above 0, with a side; both null when there is none. */
    @Column(name = "opening_balance", precision = 18, scale = 4)
    private BigDecimal openingBalance;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "opening_side", length = 2)
    private String openingSide;

    @Column(name = "credit_limit", precision = 18, scale = 4)
    private BigDecimal creditLimit;

    @Column(name = "credit_days")
    private Integer creditDays;

    @Column(name = "discount_pct", precision = 5, scale = 2)
    private BigDecimal discountPct;

    @Column(name = "cash_discount_pct", precision = 5, scale = 2)
    private BigDecimal cashDiscountPct;

    @Column(name = "special_discount_pct", precision = 5, scale = 2)
    private BigDecimal specialDiscountPct;

    @Column(name = "max_discount_pct", precision = 5, scale = 2)
    private BigDecimal maxDiscountPct;

    /** Interest on overdue: a rate and a basis, or neither. */
    @Column(name = "interest_pct", precision = 7, scale = 4)
    private BigDecimal interestPct;

    @Column(name = "interest_basis")
    private String interestBasis;

    /** A transporter of the trade module. */
    @Column(name = "transporter_id")
    private UUID transporterId;

    @Column(name = "transport_mode")
    private String transportMode;

    @Column(name = "vehicle_type")
    private String vehicleType;

    protected Party() {
    }

    /** A new party is active. */
    public Party(UUID tenantId, PartyType type, String code, String name, UUID by, Instant now) {
        super(tenantId, by, now);
        this.type = type;
        this.code = code;
        this.name = name;
        this.active = true;
    }

    /** Null for no opening balance. */
    public void changeOpening(BigDecimal amount, String side, UUID by, Instant now) {
        this.openingBalance = amount;
        this.openingSide = amount == null ? null : side;
        touched(by, now);
    }

    /** Raises the opening balance by one outstanding bill, so the balance stays the sum of the bills. */
    public void addOpeningBill(BigDecimal amount, String side, UUID by, Instant now) {
        changeOpening(openingBalance == null ? amount : openingBalance.add(amount), side, by, now);
    }

    public void changeDiscounts(DiscountDefaults d, UUID by, Instant now) {
        this.discountPct = d.discountPct();
        this.cashDiscountPct = d.cashDiscountPct();
        this.specialDiscountPct = d.specialDiscountPct();
        this.maxDiscountPct = d.maxDiscountPct();
        touched(by, now);
    }

    /** Null takes the customer out of their group. */
    public void changeGroup(CustomerGroup group, UUID by, Instant now) {
        this.group = group;
        touched(by, now);
    }

    public void changeInterest(BigDecimal pct, String basis, UUID by, Instant now) {
        this.interestPct = pct == null ? null : pct.setScale(4, RoundingMode.HALF_UP);
        this.interestBasis = basis;
        touched(by, now);
    }

    public void changeTransport(UUID transporterId, String mode, String vehicle, UUID by, Instant now) {
        this.transporterId = transporterId;
        this.transportMode = mode;
        this.vehicleType = vehicle;
        touched(by, now);
    }

    public DiscountDefaults discounts() {
        return new DiscountDefaults(discountPct, cashDiscountPct, specialDiscountPct, maxDiscountPct);
    }

    public boolean isSupplier() {
        return type == PartyType.SUPPLIER;
    }

    public boolean isMerged() {
        return mergedIntoId != null;
    }

    public PartyType getType() {
        return type;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public boolean isActive() {
        return active;
    }

    public CustomerGroup getGroup() {
        return group;
    }

    public BigDecimal getOpeningBalance() {
        return openingBalance;
    }

    public String getOpeningSide() {
        return openingSide;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public Integer getCreditDays() {
        return creditDays;
    }

    public BigDecimal getInterestPct() {
        return interestPct;
    }

    public String getInterestBasis() {
        return interestBasis;
    }

    public UUID getTransporterId() {
        return transporterId;
    }

    public String getTransportMode() {
        return transportMode;
    }

    public String getVehicleType() {
        return vehicleType;
    }
}
