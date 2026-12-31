package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A sales invoice: a counter bill (RETAIL) or a wholesale invoice. A posted one never changes; it is put right with a
 * credit or debit note. Prices, taxes and the customer's details are copied onto it.
 */
@Entity
@Table(name = "sales_invoice")
@BatchSize(size = 100)
public class SalesInvoice extends TenantScopedEntity {

    /** Where the bill belongs and its number. */
    public record Place(UUID branchId, UUID companyId, UUID fyId, String docNo, LocalDate docDate) {
    }

    /** Who bought, as on the day. {@code walkIn} null for a saved customer. */
    public record Buyer(UUID partyId, String name, String gstin, String placeOfSupply, WalkIn walkIn) {
    }

    /** The prescription, or without one the doctor named on the bill. */
    public record Prescribed(UUID prescriptionId, UUID doctorId, String doctorName) {
    }

    /** {@code billOfSupply}: no GST is charged. */
    public record Tax(boolean billOfSupply, boolean composition) {
    }

    @Embeddable
    public record Totals(
            @Column(name = "gross_total") BigDecimal grossTotal, @Column(name = "discount_total") BigDecimal discountTotal,
            @Column(name = "bill_discount_total") BigDecimal billDiscountTotal,
            @Column(name = "offer_discount_total") BigDecimal offerDiscountTotal, @Column(name = "services_total") BigDecimal servicesTotal,
            @Column(name = "taxable_total") BigDecimal taxableTotal, @Column(name = "cgst_total") BigDecimal cgstTotal,
            @Column(name = "sgst_total") BigDecimal sgstTotal, @Column(name = "igst_total") BigDecimal igstTotal,
            @Column(name = "cess_total") BigDecimal cessTotal, @Column(name = "round_off") BigDecimal roundOff,
            @Column(name = "grand_total") BigDecimal grandTotal, @Column(name = "tendered_total") BigDecimal tenderedTotal,
            @Column(name = "change_due") BigDecimal changeDue) {
    }

    /** POS-30: a mobile is kept only with the person's consent. */
    @Embeddable
    public record WalkIn(
            @Column(name = "walkin_mobile") String walkinMobile, @JdbcTypeCode(SqlTypes.SMALLINT) @Column(name = "walkin_age") Integer walkinAge,
            @Column(name = "walkin_gender") String walkinGender, @Column(name = "walkin_address") String walkinAddress,
            @Column(name = "walkin_consent_at") Instant walkinConsentAt) {
    }

    /** The pharmacist who dispensed, copied onto the bill. */
    @Embeddable
    public record Dispenser(
            @Column(name = "pharmacist_id") UUID pharmacistId, @Column(name = "pharmacist_name") String pharmacistName,
            @Column(name = "pharmacist_reg_no") String pharmacistRegNo,
            @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "pharmacist_council_state") String pharmacistCouncilState) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "sale_type", nullable = false, updatable = false)
    private SaleType saleType;

    @Column(name = "party_id", updatable = false)
    private UUID partyId;

    @Column(name = "customer_name", updatable = false)
    private String customerName;

    @Column(name = "customer_gstin", updatable = false)
    private String customerGstin;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "place_of_supply", updatable = false)
    private String placeOfSupply;

    @Column(name = "prescription_id", updatable = false)
    private UUID prescriptionId;

    @Column(name = "doctor_id", updatable = false)
    private UUID doctorId;

    @Column(name = "doctor_name", updatable = false)
    private String doctorName;

    @Column(name = "payment_mode_label", updatable = false)
    private String paymentModeLabel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SalesInvoiceStatus status;

    @Column(name = "bill_of_supply", nullable = false, updatable = false)
    private boolean billOfSupply;

    @Column(name = "composition_scheme", nullable = false, updatable = false)
    private boolean compositionScheme;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Embedded
    private Totals totals;

    @Embedded
    private WalkIn walkIn;

    @Embedded
    private Dispenser dispenser;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<SalesLine> lines = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<SalesServiceLine> services = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    private List<SalesPayment> payments = new ArrayList<>();

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.PERSIST)
    private List<SalesSafetyAck> safetyAcks = new ArrayList<>();

    protected SalesInvoice() {
    }

    /** A counter bill is posted the moment it is made. */
    public static SalesInvoice counterBill(UUID id, UUID tenantId, Place place, Buyer buyer, Prescribed prescribed, Totals totals, String paymentLabel,
            Tax tax, Dispenser dispenser, UUID idempotencyKey, UUID by, Instant now) {
        SalesInvoice bill = new SalesInvoice(id, tenantId, place, SaleType.RETAIL, tax, idempotencyKey, by, now);
        bill.partyId = buyer.partyId();
        bill.customerName = buyer.name();
        bill.customerGstin = buyer.gstin();
        bill.placeOfSupply = buyer.placeOfSupply();
        bill.walkIn = buyer.walkIn();
        bill.prescriptionId = prescribed.prescriptionId();
        bill.doctorId = prescribed.doctorId();
        bill.doctorName = prescribed.doctorName();
        bill.totals = totals;
        bill.paymentModeLabel = paymentLabel;
        bill.dispenser = dispenser;
        bill.status = SalesInvoiceStatus.POSTED;
        bill.postedAt = now;
        return bill;
    }

    private SalesInvoice(UUID id, UUID tenantId, Place place, SaleType saleType, Tax tax, UUID idempotencyKey, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.branchId = place.branchId();
        this.companyId = place.companyId();
        this.fyId = place.fyId();
        this.docNo = place.docNo();
        this.docDate = place.docDate();
        this.saleType = saleType;
        this.billOfSupply = tax.billOfSupply();
        this.compositionScheme = tax.composition();
        this.idempotencyKey = idempotencyKey;
    }

    public void addLine(UUID lineId, SalesLine.Goods goods, SalesLine.Quantity quantity, SalesLine.Amounts amounts, SalesLine.Switched switched) {
        lines.add(new SalesLine(this, lineId, lines.size() + 1, goods, quantity, amounts, switched));
    }

    public void addService(SalesServiceLine.Service service) {
        services.add(new SalesServiceLine(this, services.size() + 1, service));
    }

    public void addPayment(SalesPayment.Taken taken) {
        payments.add(new SalesPayment(this, payments.size() + 1, taken));
    }

    /** A warning somebody confirmed (CMP-13): the medicines, never the allergy. */
    public void addSafetyAck(String kind, String medicines) {
        safetyAcks.add(new SalesSafetyAck(this, kind, medicines));
    }

    public boolean isLive() {
        return status != SalesInvoiceStatus.CANCELLED;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public SaleType getSaleType() {
        return saleType;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCustomerGstin() {
        return customerGstin;
    }

    public String getPlaceOfSupply() {
        return placeOfSupply;
    }

    public UUID getPrescriptionId() {
        return prescriptionId;
    }

    public UUID getDoctorId() {
        return doctorId;
    }

    public String getDoctorName() {
        return doctorName;
    }

    public String getPaymentModeLabel() {
        return paymentModeLabel;
    }

    public SalesInvoiceStatus getStatus() {
        return status;
    }

    public boolean isBillOfSupply() {
        return billOfSupply;
    }

    public boolean isCompositionScheme() {
        return compositionScheme;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public Totals getTotals() {
        return totals;
    }

    public WalkIn getWalkIn() {
        return walkIn;
    }

    public Dispenser getDispenser() {
        return dispenser;
    }

    public List<SalesLine> getLines() {
        return lines;
    }

    public List<SalesServiceLine> getServices() {
        return services;
    }

    public List<SalesPayment> getPayments() {
        return payments;
    }
}
