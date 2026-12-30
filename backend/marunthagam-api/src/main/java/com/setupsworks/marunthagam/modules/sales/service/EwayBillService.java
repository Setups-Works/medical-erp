package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.EwayRules;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillStore;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillStore.Bill;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillStore.Counts;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillStore.NewBill;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore.Facts;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * E-way bill workflow (/gst/eway-bills, WHS-07). Marunthagam prepares and exports the data of an e-way bill for a posted invoice
 * above the threshold and records what the person got from the portal; it never generates or cancels a bill itself
 * (statutory honesty, RESEARCHED_ANSWERS R-69). Needs sales.eway.view to look and sales.eway.manage to prepare, export
 * and record. The threshold is the effective-dated reference table; state-specific limits are not loaded.
 */
@Service
public class EwayBillService {

    public static final String VIEW = "sales.eway.view";
    public static final String MANAGE = "sales.eway.manage";
    private static final List<String> STATUSES = List.of("ALL", "TO_PREPARE", "PREPARED", "GENERATED", "CANCELLED");
    private static final DateTimeFormatter PORTAL_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @Schema(name = "EwayOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "EwayOptions")
    public record Options(List<Option> modes, List<Option> vehicleTypes, String threshold, LocalDate today, int distanceMin, int distanceMax, int reasonMaxLength, int bulkMax, List<String> statuses) {
    }

    @Schema(name = "EwayRow")
    public record Row(UUID invoiceId, String docNo, LocalDate docDate, String customerName, String buyerGstin, String value, UUID billId, String status, String ewbNo, LocalDate validUntil, long version) {
    }

    @Schema(name = "EwaySummary")
    public record Summary(long toPrepare, long prepared, long generated, long cancelled, String threshold) {
    }

    @Schema(name = "EwayPage")
    public record Page(List<Row> items, Summary summary, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "EwayBillDetail")
    public record Detail(UUID id, UUID invoiceId, String docNo, LocalDate docDate, String customerName, String buyerGstin, String value, String status, String transportMode, String vehicleType, String vehicleNo,
            String transporterGstin, String transporterName, String transDocNo, LocalDate transDocDate, int distanceKm, int validityDays, String ewbNo, LocalDate generatedOn, LocalDate validUntil,
            java.time.Instant cancelledAt, String cancelReason, long version) {
    }

    @Schema(name = "EwayReadiness")
    public record Readiness(UUID invoiceId, String docNo, String value, boolean aboveThreshold, boolean hasLiveBill, List<String> missing, boolean canPrepare, String threshold, String vehicleHint, String transporterHint, String lrNo) {
    }

    public record PartB(String transportMode, String vehicleType, String vehicleNo, String transporterGstin, String transporterName, String transDocNo, LocalDate transDocDate, Integer distanceKm) {
    }

    private final EwayBillStore store;
    private final WholesaleInvoiceStore invoices;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    EwayBillService(EwayBillStore store, WholesaleInvoiceStore invoices, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.invoices = invoices;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(IST));
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(store.options("transport_mode").stream().map(o -> new Option(o.code(), o.label())).toList(), store.options("vehicle_type").stream().map(o -> new Option(o.code(), o.label())).toList(),
                money(store.threshold(today())), today(), EwayRules.DISTANCE_MIN, EwayRules.DISTANCE_MAX, EwayRules.REASON_MAX, EwayRules.BULK_MAX, STATUSES);
    }

    @Transactional(readOnly = true)
    public Page list(String status, String q, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? "ALL" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_STATUS_INVALID", "Choose to prepare, prepared, generated, cancelled or all.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        BigDecimal threshold = store.threshold(today());
        long total = store.count(tenantId, st, threshold, like, from, to);
        long offset = (long) page * size;
        List<Row> rows = offset >= total ? List.of() : store.page(tenantId, st, threshold, like, from, to, (int) offset, size).stream()
                .map(r -> new Row(r.invoiceId(), r.docNo(), r.docDate(), r.customerName(), r.buyerGstin(), money(r.value()), r.billId(), r.billStatus() == null ? "TO_PREPARE" : r.billStatus(), r.ewbNo(), r.validUntil(), r.version())).toList();
        Counts c = store.counts(tenantId, threshold);
        return new Page(rows, new Summary(c.toPrepare(), c.prepared(), c.generated(), c.cancelled(), money(threshold)), page, size, total, (int) ((total + size - 1) / size));
    }

    private Bill bill(UUID id) {
        return store.find(TenantContext.requireTenantId(), id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "EWAY_BILL_NOT_FOUND", "This e-way bill doesn't exist."));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        return detail(bill(id));
    }

    private Detail detail(Bill b) {
        String buyer = invoices.facts(TenantContext.requireTenantId(), b.invoiceId()).map(Facts::buyerGstin).orElse(null);
        return new Detail(b.id(), b.invoiceId(), b.docNo(), b.docDate(), b.customerName(), buyer, money(b.value()), b.status(), b.transportMode(), b.vehicleType(), b.vehicleNo(), b.transporterGstin(), b.transporterName(),
                b.transDocNo(), b.transDocDate(), b.distanceKm(), EwayRules.validityDays(b.distanceKm(), "ODC".equals(b.vehicleType())), b.ewbNo(), b.generatedOn(), b.validUntil(), b.cancelledAt(), b.cancelReason(), b.version());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** What is missing for the portal file, in words (Part A: the seller, the buyer's place and an HSN on every medicine). */
    private List<String> missing(Facts f, UUID invoiceId) {
        List<String> m = new ArrayList<>();
        if (blank(f.sellerGstin())) {
            m.add("your company's GSTIN");
        }
        if (blank(f.sellerPin()) || blank(f.sellerAddress()) || blank(f.sellerState())) {
            m.add("your company's address, PIN and state");
        }
        if (blank(f.buyerPin()) || blank(f.buyerAddress()) || blank(f.buyerState())) {
            m.add("the customer's address, PIN and state");
        }
        if (store.lines(TenantContext.requireTenantId(), invoiceId).stream().anyMatch(l -> blank(l.hsn()))) {
            m.add("an HSN code on every medicine");
        }
        return m;
    }

    /** What the invoice needs before a bill can be prepared, and what the invoice's dispatch details already say (to prefill Part B). */
    @Transactional(readOnly = true)
    public Readiness readiness(UUID invoiceId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Facts f = invoices.facts(tenantId, invoiceId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "EWAY_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        BigDecimal threshold = store.threshold(today());
        boolean posted = "POSTED".equals(f.status());
        boolean above = f.grandTotal().compareTo(threshold) > 0;
        boolean live = store.liveForInvoice(tenantId, invoiceId).isPresent();
        List<String> missing = posted ? missing(f, invoiceId) : List.of("a posted invoice");
        var dispatch = invoices.dispatch(tenantId, invoiceId);
        return new Readiness(invoiceId, f.docNo(), money(f.grandTotal()), above, live, missing, posted && above && !live && missing.isEmpty() && permissions.has(MANAGE), money(threshold),
                dispatch.map(WholesaleInvoiceStore.Dispatch::vehicleNo).orElse(null), dispatch.map(WholesaleInvoiceStore.Dispatch::transporterName).orElse(null), dispatch.map(WholesaleInvoiceStore.Dispatch::lrNo).orElse(null));
    }

    private NewBill checkPartB(PartB p, Facts f, UUID invoiceId) {
        if (p == null || blank(p.transportMode()) || !store.options("transport_mode").stream().anyMatch(o -> o.code().equals(p.transportMode()))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_MODE_INVALID", "Choose the mode of transport.");
        }
        String vt = blank(p.vehicleType()) ? null : p.vehicleType().trim().toUpperCase(Locale.ROOT);
        if (vt != null && !store.options("vehicle_type").stream().anyMatch(o -> o.code().equals(vt))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_VEHICLE_TYPE_INVALID", "Choose a vehicle type from the list.");
        }
        String vehicle = blank(p.vehicleNo()) ? null : p.vehicleNo().trim().toUpperCase(Locale.ROOT);
        if (vehicle != null && !EwayRules.VEHICLE.matcher(vehicle).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_VEHICLE_INVALID", "Enter the vehicle number with 4 to 15 letters or digits, e.g. TN 09 AB 1234.");
        }
        String tg = blank(p.transporterGstin()) ? null : p.transporterGstin().trim().toUpperCase(Locale.ROOT);
        if (tg != null && !EwayRules.GSTIN.matcher(tg).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_TRANSPORTER_GSTIN_INVALID", "Enter the transporter's 15-character GSTIN.");
        }
        String tn = blank(p.transporterName()) ? null : p.transporterName().trim();
        if (tn != null && tn.length() > EwayRules.TRANSPORTER_NAME_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_TRANSPORTER_NAME_INVALID", "Use at most " + EwayRules.TRANSPORTER_NAME_MAX + " characters for the transporter's name.");
        }
        String doc = blank(p.transDocNo()) ? null : p.transDocNo().trim();
        if (doc != null && doc.length() > EwayRules.TRANS_DOC_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_TRANS_DOC_INVALID", "Use at most " + EwayRules.TRANS_DOC_MAX + " characters for the transport document number.");
        }
        if ((doc == null) != (p.transDocDate() == null)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_TRANS_DOC_INVALID", "Give both the transport document number and its date, or neither.");
        }
        if (p.transDocDate() != null && (p.transDocDate().isBefore(f.docDate()) || p.transDocDate().isAfter(today()))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_TRANS_DOC_DATE_INVALID", "The transport document date must be between the invoice date and today.");
        }
        if ("ROAD".equals(p.transportMode()) && vehicle == null && tg == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_PART_B_REQUIRED", "By road, give the vehicle number or the transporter's GSTIN.");
        }
        if (!"ROAD".equals(p.transportMode()) && doc == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_PART_B_REQUIRED", "By rail, air or ship, give the transport document number and date.");
        }
        if (p.distanceKm() == null || p.distanceKm() < EwayRules.DISTANCE_MIN || p.distanceKm() > EwayRules.DISTANCE_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_DISTANCE_INVALID", "Enter the distance in km, from " + EwayRules.DISTANCE_MIN + " to " + EwayRules.DISTANCE_MAX + ".");
        }
        return new NewBill(f.branchId(), invoiceId, f.docNo(), f.docDate(), f.buyerName(), f.grandTotal(), p.transportMode(), vt, vehicle, tg, tn, doc, p.transDocDate(), p.distanceKm());
    }

    @Transactional
    public Detail prepare(UUID invoiceId, PartB partB) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Facts f = invoices.facts(tenantId, invoiceId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "EWAY_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        if (!"POSTED".equals(f.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_INVOICE_NOT_POSTED", "Only a posted invoice can have an e-way bill.");
        }
        if (f.grandTotal().compareTo(store.threshold(today())) <= 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EWAY_BELOW_THRESHOLD", "This invoice is not above the e-way bill limit of " + money(store.threshold(today())) + ".");
        }
        List<String> missing = missing(f, invoiceId);
        if (!missing.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EWAY_DATA_MISSING", "The e-way bill needs " + String.join(", ", missing) + ".");
        }
        NewBill b = checkPartB(partB, f, invoiceId);
        UUID id = com.setupsworks.marunthagam.common.persistence.Uuids.v7();
        try {
            store.insert(tenantId, id, b, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_ALREADY_PREPARED", "This invoice already has an e-way bill. Open it, or cancel it first.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.EWAY_BILL, id, "Prepared the e-way bill data of invoice " + f.docNo()).after(Map.of("invoice", f.docNo(), "value", money(f.grandTotal()), "mode", b.transportMode())));
        return detail(bill(id));
    }

    @Transactional
    public Detail updatePartB(UUID id, PartB partB, String ifMatch) {
        permissions.require(MANAGE);
        Bill cur = bill(id);
        Facts f = invoices.facts(TenantContext.requireTenantId(), cur.invoiceId()).orElseThrow();
        NewBill b = checkPartB(partB, f, cur.invoiceId());
        if (!"PREPARED".equals(cur.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill can be changed. A generated one is changed on the portal.");
        }
        if (!store.updatePartB(TenantContext.requireTenantId(), id, Versions.fromIfMatch(ifMatch), b, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Somebody changed this bill. Reload it and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Changed the transport details of the e-way bill of " + cur.docNo()));
        return detail(bill(id));
    }

    /** Records the number the portal gave. The date can't be before the invoice or in the future; validity not before it. */
    @Transactional
    public Detail recordGenerated(UUID id, String ewbNo, LocalDate generatedOn, LocalDate validUntil, String ifMatch) {
        permissions.require(MANAGE);
        Bill cur = bill(id);
        String no = ewbNo == null ? "" : ewbNo.replaceAll("\\s", "");
        if (!EwayRules.EWB_NO.matcher(no).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_NUMBER_INVALID", "The e-way bill number has 12 or 14 digits.");
        }
        if (generatedOn == null || generatedOn.isBefore(cur.docDate()) || generatedOn.isAfter(today())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_GENERATED_DATE_INVALID", "The date it was generated must be between the invoice date and today.");
        }
        if (validUntil == null || validUntil.isBefore(generatedOn)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_VALID_UNTIL_INVALID", "The valid-until date can't be before the day it was generated.");
        }
        if (!"PREPARED".equals(cur.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill can be marked as generated.");
        }
        try {
            if (!store.markGenerated(TenantContext.requireTenantId(), id, Versions.fromIfMatch(ifMatch), no, generatedOn, validUntil, TenantContext.userId().orElse(null), clock.instant())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Somebody changed this bill. Reload it and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NUMBER_TAKEN", "Another bill already has this e-way bill number.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Recorded e-way bill number " + no + " for invoice " + cur.docNo()));
        return detail(bill(id));
    }

    @Transactional
    public Detail cancel(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        Bill cur = bill(id);
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty() || why.length() > EwayRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_REASON_INVALID", "Give a reason of up to " + EwayRules.REASON_MAX + " characters.");
        }
        if ("CANCELLED".equals(cur.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NOT_PREPARED", "This bill is already cancelled.");
        }
        if (!store.markCancelled(TenantContext.requireTenantId(), id, Versions.fromIfMatch(ifMatch), why, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Somebody changed this bill. Reload it and try again.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Cancelled the e-way bill of invoice " + cur.docNo() + " (on the portal this is done by the person within 24 hours)"));
        return detail(bill(id));
    }

    /** The portal's bulk-upload file for the chosen prepared or generated bills. The file is a draft for the person to upload; it files nothing. */
    @Transactional
    public String export(List<UUID> ids) {
        permissions.require(MANAGE);
        if (ids == null || ids.isEmpty() || ids.size() > EwayRules.BULK_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EWAY_BULK_SIZE_INVALID", "Choose 1 to " + EwayRules.BULK_MAX + " bills.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        List<Bill> bills = store.findMany(tenantId, ids.stream().distinct().toList());
        if (bills.size() != ids.stream().distinct().count()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "EWAY_BILL_NOT_FOUND", "A bill you chose doesn't exist.");
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Bill b : bills) {
            if ("CANCELLED".equals(b.status())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "EWAY_NOT_PREPARED", "Bill " + b.docNo() + " is cancelled and can't be exported.");
            }
            list.add(entry(tenantId, b));
        }
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.EWAY_BILL, null, "Exported the e-way bill file for " + list.size() + " invoices").after(Map.of("bills", list.size())));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", "1.0.0621");
        root.put("billLists", list);
        return json.writerWithDefaultPrettyPrinter().writeValueAsString(root);
    }

    private static BigDecimal num(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal rate(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static Object code(String stateCode) {
        try {
            return Integer.valueOf(stateCode.trim());
        } catch (NumberFormatException e) {
            return stateCode;
        }
    }

    private Map<String, Object> entry(UUID tenantId, Bill b) {
        Facts f = invoices.facts(tenantId, b.invoiceId()).orElseThrow();
        var totals = store.totals(tenantId, b.invoiceId()).orElseThrow();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userGstin", f.sellerGstin());
        m.put("supplyType", "O");
        m.put("subSupplyType", 1);
        m.put("docType", "INV");
        m.put("docNo", f.docNo());
        m.put("docDate", f.docDate().format(PORTAL_DATE));
        m.put("transType", 1);
        m.put("fromGstin", f.sellerGstin());
        m.put("fromTrdName", f.sellerName());
        m.put("fromAddr1", f.sellerAddress());
        m.put("fromPlace", f.sellerCity());
        m.put("fromPincode", code(f.sellerPin()));
        m.put("fromStateCode", code(f.sellerState()));
        m.put("actFromStateCode", code(f.sellerState()));
        m.put("toGstin", blank(f.buyerGstin()) ? "URP" : f.buyerGstin());
        m.put("toTrdName", f.buyerName());
        m.put("toAddr1", f.buyerAddress());
        m.put("toPlace", f.buyerCity());
        m.put("toPincode", code(f.buyerPin()));
        m.put("toStateCode", code(f.buyerState()));
        m.put("actToStateCode", code(f.buyerState()));
        m.put("totalValue", num(totals.taxable()));
        m.put("cgstValue", num(totals.cgst()));
        m.put("sgstValue", num(totals.sgst()));
        m.put("igstValue", num(totals.igst()));
        m.put("cessValue", num(totals.cess()));
        m.put("totInvValue", num(totals.grand()));
        m.put("transMode", EwayRules.modeCode(b.transportMode()));
        m.put("transDistance", String.valueOf(b.distanceKm()));
        if (b.transporterName() != null) {
            m.put("transporterName", b.transporterName());
        }
        if (b.transporterGstin() != null) {
            m.put("transporterId", b.transporterGstin());
        }
        if (b.transDocNo() != null) {
            m.put("transDocNo", b.transDocNo());
            m.put("transDocDate", b.transDocDate().format(PORTAL_DATE));
        }
        if (b.vehicleNo() != null) {
            m.put("vehicleNo", b.vehicleNo().replace(" ", "").replace("-", ""));
            m.put("vehicleType", "ODC".equals(b.vehicleType()) ? "O" : "R");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        int n = 1;
        for (var l : store.lines(tenantId, b.invoiceId())) {
            Map<String, Object> it = new LinkedHashMap<>();
            boolean inter = l.igst().signum() > 0;
            it.put("itemNo", n++);
            it.put("productName", l.itemName());
            it.put("productDesc", l.itemName());
            it.put("hsnCode", code(l.hsn()));
            it.put("quantity", l.qty().stripTrailingZeros().toPlainString());
            it.put("qtyUnit", "NOS");
            it.put("taxableAmount", num(l.taxable()));
            it.put("sgstRate", inter ? 0 : rate(l.gstRate().divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP)));
            it.put("cgstRate", inter ? 0 : rate(l.gstRate().divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP)));
            it.put("igstRate", inter ? rate(l.gstRate()) : 0);
            it.put("cessRate", 0);
            items.add(it);
        }
        m.put("itemList", items);
        return m;
    }
}
