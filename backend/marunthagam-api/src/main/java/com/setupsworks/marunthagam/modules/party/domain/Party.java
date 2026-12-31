package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A supplier, customer, retailer or doctor, with the terms, tax details and defaults kept on it.
 * {@code @DynamicUpdate} writes just what changed, so the key rotation that runs beside it by SQL is left alone. Every
 * {@code change...} raises the version, also when the values stay the same.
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

    /** An option of the supplier or customer types. */
    @Column(name = "party_kind")
    private String kind;

    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "print_name")
    private String printName;

    @Column(name = "registration_type")
    private String registrationType;

    private String gstin;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "state_code", length = 2)
    private String stateCode;

    private String phone;

    @Column(name = "rate_mode")
    private String rateMode;

    @Embedded
    private GstFacts gst;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Set once the party was merged into another; it stays readable and can't change any more. */
    @Column(name = "merged_into_id")
    private UUID mergedIntoId;

    @Column(name = "merged_at")
    private Instant mergedAt;

    @Column(name = "merged_by")
    private UUID mergedBy;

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

    @Column(name = "credit_max_open_bills")
    private Integer creditMaxOpenBills;

    @Column(name = "credit_max_bill_age_days")
    private Integer creditMaxBillAgeDays;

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

    @Embedded
    private StoredPan pan;

    @Column(name = "related_party", nullable = false)
    private boolean relatedParty;

    @Column(name = "tds_applicable", nullable = false)
    private boolean tdsApplicable;

    @Column(name = "tds_section")
    private String tdsSection;

    @Column(name = "msme_category")
    private String msmeCategory;

    @Column(name = "udyam_no")
    private String udyamNo;

    @Column(name = "msme_agreement_days")
    private Integer msmeAgreementDays;

    /** The scanned Udyam certificate, a file of the files module. */
    @Column(name = "udyam_file_id")
    private UUID udyamFileId;

    protected Party() {
    }

    /** A new party is active. */
    public Party(UUID tenantId, PartyDetails details, UUID by, Instant now) {
        super(tenantId, by, now);
        this.type = details.type();
        this.kind = details.kind();
        this.code = details.code();
        this.name = details.name();
        this.printName = details.printName();
        this.registrationType = details.registrationType();
        this.gstin = details.gstin();
        this.stateCode = details.stateCode();
        this.phone = details.phone();
        this.rateMode = details.rateMode();
        this.creditDays = details.creditDays();
        this.creditLimit = details.creditLimit();
        this.active = true;
    }

    /** What the GST portal said while the party was being added; part of adding, so the version stays. */
    public void recordGst(GstFacts facts) {
        this.gst = facts;
    }

    /** {@code stateCode} null keeps the state. */
    public void changeContact(String name, String phone, String stateCode, UUID by, Instant now) {
        this.name = name;
        this.phone = phone;
        if (stateCode != null) {
            this.stateCode = stateCode;
        }
        touched(by, now);
    }

    public void changeCredit(CreditTerms terms, UUID by, Instant now) {
        this.creditLimit = terms.limit();
        this.creditDays = terms.days();
        this.creditMaxOpenBills = terms.maxOpenBills();
        this.creditMaxBillAgeDays = terms.maxBillAgeDays();
        touched(by, now);
    }

    public void changeTax(TaxDetails tax, UUID by, Instant now) {
        this.pan = tax.pan();
        this.relatedParty = tax.relatedParty();
        this.tdsApplicable = tax.tdsApplicable();
        this.tdsSection = tax.tdsSection();
        this.msmeCategory = tax.msmeCategory();
        this.udyamNo = tax.udyamNo();
        this.msmeAgreementDays = tax.msmeAgreementDays();
        touched(by, now);
    }

    /** Null takes the certificate off. */
    public void changeUdyamCertificate(UUID fileId, UUID by, Instant now) {
        this.udyamFileId = fileId;
        touched(by, now);
    }

    /** This party is replaced by {@code survivor}: it goes inactive and points at it. */
    public void mergeInto(Party survivor, UUID by, Instant now) {
        this.active = false;
        this.mergedIntoId = survivor.getId();
        this.mergedAt = now;
        this.mergedBy = by;
        touched(by, now);
        survivor.touched(by, now); // a form of the survivor opened before the merge can't be saved over it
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

    /** A retail customer or a retailer. */
    public boolean isCustomer() {
        return type == PartyType.CUSTOMER || type == PartyType.RETAILER;
    }

    /** The customer's own limit and days, each else the group's (PTY-12). */
    public CreditRules.Effective effectiveCredit() {
        return CreditRules.effective(creditLimit, creditDays, group == null ? null : group.getCreditLimit(),
                group == null ? null : group.getCreditDays());
    }

    public boolean isMerged() {
        return mergedIntoId != null;
    }

    public PartyType getType() {
        return type;
    }

    public String getKind() {
        return kind;
    }

    public String getCode() {
        return code;
    }

    public String getPrintName() {
        return printName;
    }

    public String getRegistrationType() {
        return registrationType;
    }

    public String getGstin() {
        return gstin;
    }

    public String getStateCode() {
        return stateCode;
    }

    public String getPhone() {
        return phone;
    }

    public String getRateMode() {
        return rateMode;
    }

    /** Null when the GSTIN was never checked. */
    public GstFacts getGst() {
        return gst;
    }

    public UUID getMergedIntoId() {
        return mergedIntoId;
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

    public Integer getCreditMaxOpenBills() {
        return creditMaxOpenBills;
    }

    public Integer getCreditMaxBillAgeDays() {
        return creditMaxBillAgeDays;
    }

    public StoredPan getPan() {
        return pan;
    }

    public boolean isRelatedParty() {
        return relatedParty;
    }

    public boolean isTdsApplicable() {
        return tdsApplicable;
    }

    public String getTdsSection() {
        return tdsSection;
    }

    public String getMsmeCategory() {
        return msmeCategory;
    }

    public String getUdyamNo() {
        return udyamNo;
    }

    public Integer getMsmeAgreementDays() {
        return msmeAgreementDays;
    }

    public UUID getUdyamFileId() {
        return udyamFileId;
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
