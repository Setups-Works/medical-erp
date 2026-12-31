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
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.EwayBill;
import com.setupsworks.marunthagam.modules.sales.domain.EwayBillStatus;
import com.setupsworks.marunthagam.modules.sales.domain.EwayRules;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.dto.request.EwayCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.EwayGeneratedRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.EwayPartBRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.EwayPrepareRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayOptionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayReadinessResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwayRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EwaySummaryResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.EwayBillMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.EwayBillRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository.InvoiceFacts;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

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
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final EwayBillRepository bills;
    private final EwayBillMapper mapper;
    private final LookupLists lookups;
    private final InvoiceReadRepository invoices;
    private final InvoiceDispatchRepository dispatches;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    EwayBillService(EwayBillRepository bills, EwayBillMapper mapper, LookupLists lookups, InvoiceReadRepository invoices, InvoiceDispatchRepository dispatches, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.bills = bills;
        this.mapper = mapper;
        this.lookups = lookups;
        this.invoices = invoices;
        this.dispatches = dispatches;
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(IST));
    }

    private static String money(BigDecimal v) {
        return SalesText.amount(v);
    }

    @Transactional(readOnly = true)
    public EwayOptionsResponse options() {
        return new EwayOptionsResponse(options("transport_mode"), options("vehicle_type"),
                money(bills.findThreshold(today())), today(), EwayRules.DISTANCE_MIN, EwayRules.DISTANCE_MAX, EwayRules.REASON_MAX, EwayRules.BULK_MAX, STATUSES);
    }

    @Transactional(readOnly = true)
    public EwayPageResponse list(String status, String q, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? "ALL" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(st)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_STATUS_INVALID", "Choose to prepare, prepared, generated, cancelled or all.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        String pattern = search.isEmpty() ? "%" : SearchText.contains(search);
        LocalDate first = from == null ? LocalDate.EPOCH : from;
        LocalDate last = to == null ? LAST_DAY : to;
        BigDecimal threshold = bills.findThreshold(today());
        Page<EwayRowResponse> found = st.equals("CANCELLED") ? bills.findCancelled(tenantId, pattern, first, last, Paging.at(page, size)).map(mapper::toRow)
                : bills.findWork(tenantId, st, threshold, pattern, first, last, Paging.at(page, size)).map(mapper::toRow);
        EwayBillRepository.Counts c = bills.countWork(tenantId, threshold);
        return new EwayPageResponse(found.getContent(), new EwaySummaryResponse(c.getToPrepare(), c.getPrepared(), c.getGenerated(), c.getCancelled(), money(threshold)),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static EwayBill found(Optional<EwayBill> bill) {
        return bill.orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "EWAY_BILL_NOT_FOUND", "This e-way bill doesn't exist."));
    }

    /** Held until the transaction ends. */
    private EwayBill find(UUID id) {
        return found(bills.findForUpdate(TenantContext.requireTenantId(), id));
    }

    /** For sending it to the provider: nobody changes it until the answer is kept. */
    EwayBillDetailResponse hold(UUID id) {
        return detail(find(id));
    }

    private static void checkVersion(EwayBill bill, long version) {
        if (bill.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Somebody changed this bill. Reload it and try again.");
        }
    }

    @Transactional(readOnly = true)
    public EwayBillDetailResponse get(UUID id) {
        return detail(found(bills.findByTenantIdAndId(TenantContext.requireTenantId(), id)));
    }

    private EwayBillDetailResponse detail(EwayBill b) {
        return mapper.toDetail(b, invoices.findFacts(b.getTenantId(), b.getInvoiceId()).map(InvoiceFacts::getBuyerGstin).orElse(null));
    }

    private List<EwayOptionResponse> options(String list) {
        return lookups.options(list).stream().map(o -> new EwayOptionResponse(o.code(), o.label())).toList();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** What is missing for the portal file, in words (Part A: the seller, the buyer's place and an HSN on every medicine). */
    private List<String> missing(InvoiceFacts f, UUID invoiceId) {
        List<String> m = new ArrayList<>();
        if (blank(f.getSellerGstin())) {
            m.add("your company's GSTIN");
        }
        if (blank(f.getSellerPin()) || blank(f.getSellerAddress()) || blank(f.getSellerState())) {
            m.add("your company's address, PIN and state");
        }
        if (blank(f.getBuyerPin()) || blank(f.getBuyerAddress()) || blank(f.getBuyerState())) {
            m.add("the customer's address, PIN and state");
        }
        if (bills.findInvoiceLines(TenantContext.requireTenantId(), invoiceId).stream().anyMatch(l -> blank(l.getHsn()))) {
            m.add("an HSN code on every medicine");
        }
        return m;
    }

    /** What the invoice needs before a bill can be prepared, and what the invoice's dispatch details already say (to prefill Part B). */
    @Transactional(readOnly = true)
    public EwayReadinessResponse readiness(UUID invoiceId) {
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceFacts f = invoices.findFacts(tenantId, invoiceId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "EWAY_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        BigDecimal threshold = bills.findThreshold(today());
        boolean posted = "POSTED".equals(f.getStatus());
        boolean above = f.getGrandTotal().compareTo(threshold) > 0;
        boolean live = bills.existsByTenantIdAndInvoiceIdAndStatusNot(tenantId, invoiceId, EwayBillStatus.CANCELLED);
        List<String> missing = posted ? missing(f, invoiceId) : List.of("a posted invoice");
        var dispatch = dispatches.findByTenantIdAndInvoiceId(tenantId, invoiceId).map(InvoiceDispatch::getDetails);
        return new EwayReadinessResponse(invoiceId, f.getDocNo(), money(f.getGrandTotal()), above, live, missing, posted && above && !live && missing.isEmpty() && permissions.has(MANAGE), money(threshold),
                dispatch.map(InvoiceDispatch.Details::vehicleNo).orElse(null), dispatch.map(InvoiceDispatch.Details::transporterName).orElse(null), dispatch.map(InvoiceDispatch.Details::lrNo).orElse(null));
    }

    private EwayBill.Transport checkPartB(EwayPartBRequest p, InvoiceFacts f) {
        if (p == null || blank(p.transportMode()) || !lookups.contains("transport_mode", p.transportMode())) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_MODE_INVALID", "Choose the mode of transport.");
        }
        String vt = blank(p.vehicleType()) ? null : p.vehicleType().trim().toUpperCase(Locale.ROOT);
        if (vt != null && !lookups.contains("vehicle_type", vt)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_VEHICLE_TYPE_INVALID", "Choose a vehicle type from the list.");
        }
        String vehicle = blank(p.vehicleNo()) ? null : p.vehicleNo().trim().toUpperCase(Locale.ROOT);
        if (vehicle != null && !EwayRules.VEHICLE.matcher(vehicle).matches()) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_VEHICLE_INVALID", "Enter the vehicle number with 4 to 15 letters or digits, e.g. TN 09 AB 1234.");
        }
        String tg = blank(p.transporterGstin()) ? null : p.transporterGstin().trim().toUpperCase(Locale.ROOT);
        if (tg != null && !EwayRules.GSTIN.matcher(tg).matches()) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_TRANSPORTER_GSTIN_INVALID", "Enter the transporter's 15-character GSTIN.");
        }
        String tn = blank(p.transporterName()) ? null : p.transporterName().trim();
        if (tn != null && tn.length() > EwayRules.TRANSPORTER_NAME_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_TRANSPORTER_NAME_INVALID", "Use at most " + EwayRules.TRANSPORTER_NAME_MAX + " characters for the transporter's name.");
        }
        String doc = blank(p.transDocNo()) ? null : p.transDocNo().trim();
        if (doc != null && doc.length() > EwayRules.TRANS_DOC_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_TRANS_DOC_INVALID", "Use at most " + EwayRules.TRANS_DOC_MAX + " characters for the transport document number.");
        }
        if ((doc == null) != (p.transDocDate() == null)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_TRANS_DOC_INVALID", "Give both the transport document number and its date, or neither.");
        }
        if (p.transDocDate() != null && (p.transDocDate().isBefore(f.getDocDate()) || p.transDocDate().isAfter(today()))) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_TRANS_DOC_DATE_INVALID", "The transport document date must be between the invoice date and today.");
        }
        if ("ROAD".equals(p.transportMode()) && vehicle == null && tg == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_PART_B_REQUIRED", "By road, give the vehicle number or the transporter's GSTIN.");
        }
        if (!"ROAD".equals(p.transportMode()) && doc == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_PART_B_REQUIRED", "By rail, air or ship, give the transport document number and date.");
        }
        if (p.distanceKm() == null || p.distanceKm() < EwayRules.DISTANCE_MIN || p.distanceKm() > EwayRules.DISTANCE_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_DISTANCE_INVALID", "Enter the distance in km, from " + EwayRules.DISTANCE_MIN + " to " + EwayRules.DISTANCE_MAX + ".");
        }
        return new EwayBill.Transport(p.transportMode(), vt, vehicle, tg, tn, doc, p.transDocDate(), p.distanceKm());
    }

    @Transactional
    public EwayBillDetailResponse prepare(EwayPrepareRequest in) {
        UUID invoiceId = in.invoiceId();
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceFacts f = invoices.findFacts(tenantId, invoiceId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "EWAY_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        if (!"POSTED".equals(f.getStatus())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_INVOICE_NOT_POSTED", "Only a posted invoice can have an e-way bill.");
        }
        if (f.getGrandTotal().compareTo(bills.findThreshold(today())) <= 0) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "EWAY_BELOW_THRESHOLD", "This invoice is not above the e-way bill limit of " + money(bills.findThreshold(today())) + ".");
        }
        List<String> missing = missing(f, invoiceId);
        if (!missing.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "EWAY_DATA_MISSING", "The e-way bill needs " + String.join(", ", missing) + ".");
        }
        EwayBill.Transport transport = checkPartB(in.partB(), f);
        // Two people preparing the same invoice: the second waits here, then sees the first one's bill.
        bills.lockKey("eway-invoice:" + tenantId + ":" + invoiceId);
        if (bills.existsByTenantIdAndInvoiceIdAndStatusNot(tenantId, invoiceId, EwayBillStatus.CANCELLED)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_ALREADY_PREPARED", "This invoice already has an e-way bill. Open it, or cancel it first.");
        }
        EwayBill made = bills.saveAndFlush(new EwayBill(tenantId, new EwayBill.Invoice(f.getBranchId(), invoiceId, f.getDocNo(), f.getDocDate(), f.getBuyerName(), f.getGrandTotal()),
                transport, TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.EWAY_BILL, made.getId(), "Prepared the e-way bill data of invoice " + f.getDocNo()).after(Map.of("invoice", f.getDocNo(), "value", money(f.getGrandTotal()), "mode", transport.mode())));
        return detail(made);
    }

    @Transactional
    public EwayBillDetailResponse updatePartB(UUID id, EwayPartBRequest in, long version) {
        EwayBill cur = find(id);
        InvoiceFacts f = invoices.findFacts(TenantContext.requireTenantId(), cur.getInvoiceId()).orElseThrow();
        EwayBill.Transport transport = checkPartB(in, f);
        if (cur.getStatus() != EwayBillStatus.PREPARED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill can be changed. A generated one is changed on the portal.");
        }
        checkVersion(cur, version);
        cur.change(transport, TenantContext.userId().orElse(null), clock.instant());
        bills.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Changed the transport details of the e-way bill of " + cur.getDocNo()));
        return detail(cur);
    }

    /** Records the number the portal gave. The date can't be before the invoice or in the future; validity not before it. */
    @Transactional
    public EwayBillDetailResponse recordGenerated(UUID id, EwayGeneratedRequest in, long version) {
        LocalDate generatedOn = in.generatedOn();
        LocalDate validUntil = in.validUntil();
        EwayBill cur = find(id);
        String no = in.ewbNo() == null ? "" : in.ewbNo().replaceAll("\\s", "");
        if (!EwayRules.EWB_NO.matcher(no).matches()) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_NUMBER_INVALID", "The e-way bill number has 12 or 14 digits.");
        }
        if (generatedOn == null || generatedOn.isBefore(cur.getDocDate()) || generatedOn.isAfter(today())) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_GENERATED_DATE_INVALID", "The date it was generated must be between the invoice date and today.");
        }
        if (validUntil == null || validUntil.isBefore(generatedOn)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_VALID_UNTIL_INVALID", "The valid-until date can't be before the day it was generated.");
        }
        if (cur.getStatus() != EwayBillStatus.PREPARED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NOT_PREPARED", "Only a prepared bill can be marked as generated.");
        }
        checkVersion(cur, version);
        UUID tenantId = cur.getTenantId();
        bills.lockKey("eway-number:" + tenantId + ":" + no);
        if (bills.existsByTenantIdAndEwbNoAndStatusNotAndIdNot(tenantId, no, EwayBillStatus.CANCELLED, id)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NUMBER_TAKEN", "Another bill already has this e-way bill number.");
        }
        cur.generated(no, generatedOn, validUntil, TenantContext.userId().orElse(null), clock.instant());
        bills.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Recorded e-way bill number " + no + " for invoice " + cur.getDocNo()));
        return detail(cur);
    }

    @Transactional
    public EwayBillDetailResponse cancel(UUID id, EwayCancelRequest in, long version) {
        EwayBill cur = find(id);
        String why = in.reason() == null ? "" : in.reason().trim();
        if (why.isEmpty() || why.length() > EwayRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_REASON_INVALID", "Give a reason of up to " + EwayRules.REASON_MAX + " characters.");
        }
        if (cur.getStatus() == EwayBillStatus.CANCELLED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NOT_PREPARED", "This bill is already cancelled.");
        }
        checkVersion(cur, version);
        cur.cancel(why, TenantContext.userId().orElse(null), clock.instant());
        bills.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.EWAY_BILL, id, "Cancelled the e-way bill of invoice " + cur.getDocNo() + " (on the portal this is done by the person within 24 hours)"));
        return detail(cur);
    }

    /** The portal's bulk-upload file for the chosen prepared or generated bills. The file is a draft for the person to upload; it files nothing. */
    @Transactional
    public String export(List<UUID> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > EwayRules.BULK_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EWAY_BULK_SIZE_INVALID", "Choose 1 to " + EwayRules.BULK_MAX + " bills.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        List<EwayBill> chosen = bills.findByTenantIdAndIdInOrderByDocDateAscDocNoAsc(tenantId, ids.stream().distinct().toList());
        if (chosen.size() != ids.stream().distinct().count()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "EWAY_BILL_NOT_FOUND", "A bill you chose doesn't exist.");
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (EwayBill b : chosen) {
            if (b.getStatus() == EwayBillStatus.CANCELLED) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "EWAY_NOT_PREPARED", "Bill " + b.getDocNo() + " is cancelled and can't be exported.");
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

    private Map<String, Object> entry(UUID tenantId, EwayBill b) {
        InvoiceFacts f = invoices.findFacts(tenantId, b.getInvoiceId()).orElseThrow();
        var totals = bills.findInvoiceTotals(tenantId, b.getInvoiceId()).orElseThrow();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("userGstin", f.getSellerGstin());
        m.put("supplyType", "O");
        m.put("subSupplyType", 1);
        m.put("docType", "INV");
        m.put("docNo", f.getDocNo());
        m.put("docDate", f.getDocDate().format(PORTAL_DATE));
        m.put("transType", 1);
        m.put("fromGstin", f.getSellerGstin());
        m.put("fromTrdName", f.getSellerName());
        m.put("fromAddr1", f.getSellerAddress());
        m.put("fromPlace", f.getSellerCity());
        m.put("fromPincode", code(f.getSellerPin()));
        m.put("fromStateCode", code(f.getSellerState()));
        m.put("actFromStateCode", code(f.getSellerState()));
        m.put("toGstin", blank(f.getBuyerGstin()) ? "URP" : f.getBuyerGstin());
        m.put("toTrdName", f.getBuyerName());
        m.put("toAddr1", f.getBuyerAddress());
        m.put("toPlace", f.getBuyerCity());
        m.put("toPincode", code(f.getBuyerPin()));
        m.put("toStateCode", code(f.getBuyerState()));
        m.put("actToStateCode", code(f.getBuyerState()));
        m.put("totalValue", num(totals.getTaxable()));
        m.put("cgstValue", num(totals.getCgst()));
        m.put("sgstValue", num(totals.getSgst()));
        m.put("igstValue", num(totals.getIgst()));
        m.put("cessValue", num(totals.getCess()));
        m.put("totInvValue", num(totals.getGrand()));
        m.put("transMode", EwayRules.modeCode(b.getTransportMode()));
        m.put("transDistance", String.valueOf(b.getDistanceKm()));
        if (b.getTransporterName() != null) {
            m.put("transporterName", b.getTransporterName());
        }
        if (b.getTransporterGstin() != null) {
            m.put("transporterId", b.getTransporterGstin());
        }
        if (b.getTransDocNo() != null) {
            m.put("transDocNo", b.getTransDocNo());
            m.put("transDocDate", b.getTransDocDate().format(PORTAL_DATE));
        }
        if (b.getVehicleNo() != null) {
            m.put("vehicleNo", b.getVehicleNo().replace(" ", "").replace("-", ""));
            m.put("vehicleType", b.isOverDimensional() ? "O" : "R");
        }
        List<Map<String, Object>> items = new ArrayList<>();
        int n = 1;
        for (var l : bills.findInvoiceLines(tenantId, b.getInvoiceId())) {
            Map<String, Object> it = new LinkedHashMap<>();
            boolean inter = l.getIgst().signum() > 0;
            it.put("itemNo", n++);
            it.put("productName", l.getItemName());
            it.put("productDesc", l.getItemName());
            it.put("hsnCode", code(l.getHsn()));
            it.put("quantity", l.getQty().stripTrailingZeros().toPlainString());
            it.put("qtyUnit", "NOS");
            it.put("taxableAmount", num(l.getTaxable()));
            it.put("sgstRate", inter ? 0 : rate(l.getGstRate().divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP)));
            it.put("cgstRate", inter ? 0 : rate(l.getGstRate().divide(BigDecimal.valueOf(2), 4, RoundingMode.HALF_UP)));
            it.put("igstRate", inter ? rate(l.getGstRate()) : 0);
            it.put("cessRate", 0);
            items.add(it);
        }
        m.put("itemList", items);
        return m;
    }
}
