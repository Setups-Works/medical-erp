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
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OptimisticLock;
import org.hibernate.type.SqlTypes;

/**
 * A sales invoice: a counter bill (RETAIL) or a wholesale invoice. A posted one never changes; it is put right with a
 * credit or debit note. Prices, taxes and the customer's details are copied onto it.
 */
@Entity
@Table(name = "sales_invoice")
@BatchSize(size = 100)
@DynamicUpdate
public class SalesInvoice extends TenantScopedEntity {

    private static final String STANDARD_TEMPLATE = "A4";
    private static final String UNNUMBERED = "DRAFT-";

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

    /** TCS is collected on top; TDS is what the buyer holds back when paying, so it never raises the invoice. */
    @Embeddable
    public record Withheld(
            @Column(name = "tcs_pct") BigDecimal tcsPct, @Column(name = "tcs_amount") BigDecimal tcsAmount,
            @Column(name = "tds_pct") BigDecimal tdsPct, @Column(name = "tds_amount") BigDecimal tdsAmount) {

        static final Withheld NONE = new Withheld(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /** The additional charges (DOC-06) before GST, and their GST. Both are in the grand total. */
    @Embeddable
    public record Charged(
            @Column(name = "charges_total") BigDecimal chargesTotal, @Column(name = "charges_gst_total") BigDecimal chargesGstTotal) {

        static final Charged NONE = new Charged(BigDecimal.ZERO, BigDecimal.ZERO);
    }

    /** The drug licences printed on the bill. */
    @Embeddable
    public record DrugLicences(@Column(name = "buyer_dl_no") String buyerDlNo, @Column(name = "seller_dl_no") String sellerDlNo) {
    }

    /** The buyer, salesman, due date and dues a wholesale invoice shows, as they were when it was posted (DOC-07). */
    @Embeddable
    public record TradeTerms(
            @Column(name = "due_date") LocalDate dueDate, @Column(name = "salesman_id") UUID salesmanId,
            @Column(name = "salesman_name") String salesmanName, @Column(name = "salesman_mobile") String salesmanMobile,
            @Column(name = "buyer_code") String buyerCode, @Column(name = "buyer_address") String buyerAddress,
            @Column(name = "buyer_pincode") String buyerPincode, @Column(name = "buyer_phone") String buyerPhone,
            @Column(name = "buyer_licences") String buyerLicences, @Column(name = "outstanding_total") BigDecimal outstandingTotal,
            @Column(name = "due_bill_count") Integer dueBillCount) {
    }

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "fy_id", nullable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false)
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

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "print_template", nullable = false, updatable = false)
    private String printTemplate;

    @Column(name = "sales_order_id", updatable = false)
    private UUID salesOrderId;

    /** In the QR of a printed bill. Setting it is no change to the bill, so the version stays. */
    @OptimisticLock(excluded = true)
    @Column(name = "verify_token")
    private String verifyToken;

    @Embedded
    private Withheld withheld;

    @Embedded
    private Charged charged;

    @Embedded
    private DrugLicences drugLicences;

    @OptimisticLock(excluded = true)
    @Embedded
    private TradeTerms tradeTerms;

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
    @OrderBy("billed.kind")
    private List<InvoiceCharge> charges = new ArrayList<>();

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
        bill.postedAt = bill.getCreatedAt();
        bill.printTemplate = STANDARD_TEMPLATE;
        bill.withheld = Withheld.NONE;
        bill.charged = Charged.NONE;
        return bill;
    }

    /** An invoice typed in the office, not posted yet. {@code salesOrderId}: the order it was made from, if any. */
    public static SalesInvoice draft(UUID id, UUID tenantId, Place place, SaleType saleType, Buyer buyer, Totals totals, Charged charged,
            Withheld withheld, DrugLicences drugLicences, String paymentLabel, String printTemplate, Tax tax, Dispenser dispenser, UUID salesOrderId,
            UUID idempotencyKey, UUID by, Instant now) {
        SalesInvoice draft = new SalesInvoice(id, tenantId, place, saleType, tax, idempotencyKey, by, now);
        draft.partyId = buyer.partyId();
        draft.customerName = buyer.name();
        draft.customerGstin = buyer.gstin();
        draft.placeOfSupply = buyer.placeOfSupply();
        draft.totals = totals;
        draft.charged = charged;
        draft.withheld = withheld;
        draft.drugLicences = drugLicences;
        draft.paymentModeLabel = paymentLabel;
        draft.printTemplate = printTemplate;
        draft.dispenser = dispenser;
        draft.salesOrderId = salesOrderId;
        draft.status = SalesInvoiceStatus.DRAFT;
        return draft;
    }

    /** What stands in for the number until the invoice is posted, so a draft never uses one up. */
    public static String placeholderNo(UUID id) {
        return UNNUMBERED + id.toString().replace("-", "");
    }

    public boolean isNumbered() {
        return !docNo.startsWith(UNNUMBERED);
    }

    /** Gives a draft its place in the series, on the day it is posted. */
    public void number(String number, UUID yearId, LocalDate on) {
        if (status != SalesInvoiceStatus.DRAFT || isNumbered()) {
            throw new IllegalStateException("Only a draft without a number can be numbered.");
        }
        docNo = number;
        fyId = yearId;
        docDate = on;
    }

    public void post(UUID by, Instant now) {
        touched(by, now);
        status = SalesInvoiceStatus.POSTED;
        postedAt = getUpdatedAt();
    }

    /** Once only: what the paper showed on the day stays. */
    public void keep(TradeTerms terms) {
        if (tradeTerms == null || tradeTerms.dueDate() == null) {
            tradeTerms = terms;
        }
    }

    /** The token of the bill's QR; {@code fresh} becomes it when the bill has none. */
    public String verifyToken(String fresh) {
        if (verifyToken == null) {
            verifyToken = fresh;
        }
        return verifyToken;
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
        lines.add(new SalesLine(this, lineId, lines.size() + 1, goods, quantity, amounts, switched, SalesLine.Terms.NONE));
    }

    public void addTradeLine(UUID lineId, SalesLine.Goods goods, SalesLine.Quantity quantity, SalesLine.Amounts amounts, SalesLine.Terms terms) {
        lines.add(new SalesLine(this, lineId, lines.size() + 1, goods, quantity, amounts, null, terms));
    }

    public void addCharge(InvoiceCharge.Billed billed) {
        charges.add(new InvoiceCharge(this, billed));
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

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public String getCancelReason() {
        return cancelReason;
    }

    public String getPrintTemplate() {
        return printTemplate;
    }

    public UUID getSalesOrderId() {
        return salesOrderId;
    }

    public String getVerifyToken() {
        return verifyToken;
    }

    public Withheld getWithheld() {
        return withheld;
    }

    public Charged getCharged() {
        return charged;
    }

    public DrugLicences getDrugLicences() {
        return drugLicences;
    }

    public TradeTerms getTradeTerms() {
        return tradeTerms;
    }

    public List<InvoiceCharge> getCharges() {
        return charges;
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
