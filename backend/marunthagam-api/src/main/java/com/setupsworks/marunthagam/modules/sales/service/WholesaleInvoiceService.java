package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceCharge;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.dto.request.EInvoiceCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.WholesaleDispatchRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.CombinedBillDocumentResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CombinedBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CombinedBillSectionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceCancelReasonResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleChargeResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleDispatchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleEInvoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleInvoiceOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.WholesaleInvoiceResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.WholesaleInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository.InvoiceFacts;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The wholesale invoice page (WHS-06, WHS-15, WHS-16, DOC-06): one posted invoice with its dispatch details, additional charges, the combined distributor
 * bill (sales, less sales return, less breakage / expiry return, add replacement, netted) and its e-invoice. Reading needs sales.invoice.view; dispatch
 * details need sales.invoice.dispatch and the e-invoice sales.invoice.einvoice. The tax invoice and each credit note stay separate documents with their own
 * numbers; the combined bill is a presentation that adds them up. E-invoicing ships OFF (einvoice.enabled) and goes through the provider chosen in
 * einvoice.provider; TEST (never leaves the server) or GSP (the business's own account). Builder's rules, confidence C (see RESEARCHED_ANSWERS.md).
 */
@Service
public class WholesaleInvoiceService {

    public static final String DISPATCH = "sales.invoice.dispatch";
    public static final String EINVOICE = "sales.invoice.einvoice";
    /** The portal's CnlRem field. */
    private static final int CANCEL_REMARK_MAX = 100;
    private static final DateTimeFormatter IRP_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final BigDecimal CRORE = new BigDecimal("10000000");

    private final SalesInvoiceRepository invoiceRows;
    private final InvoiceReadRepository reads;
    private final InvoiceDispatchRepository dispatches;
    private final WholesaleInvoiceMapper mapper;
    private final SalesInvoiceService invoices;
    private final WholesaleInvoiceProperties properties;
    private final GspProperties gsp;
    private final TransporterDirectory transporters;
    private final LookupLists lookups;
    private final SettingsFacade settings;
    private final List<EInvoiceProvider> providers;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    WholesaleInvoiceService(SalesInvoiceRepository invoiceRows, InvoiceReadRepository reads, InvoiceDispatchRepository dispatches, WholesaleInvoiceMapper mapper, SalesInvoiceService invoices, WholesaleInvoiceProperties properties, GspProperties gsp, TransporterDirectory transporters, LookupLists lookups, SettingsFacade settings,
            List<EInvoiceProvider> providers, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.invoiceRows = invoiceRows;
        this.reads = reads;
        this.dispatches = dispatches;
        this.mapper = mapper;
        this.invoices = invoices;
        this.properties = properties;
        this.gsp = gsp;
        this.transporters = transporters;
        this.lookups = lookups;
        this.settings = settings;
        this.providers = providers;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** What the invoice form needs: the kinds of additional charge and how GST is treated on them (the setting billing.charges_gst). */
    @Transactional(readOnly = true)
    public WholesaleInvoiceOptionsResponse options() {
        return new WholesaleInvoiceOptionsResponse(lookups.options("invoice_charge_kind").stream().map(mapper::toChargeKind).toList(), settings.option("billing.charges_gst"));
    }

    @Transactional(readOnly = true)
    public WholesaleInvoiceResponse get(UUID id) {
        var invoice = invoices.get(id); // needs sales.invoice.view; a draft or another business's invoice is a 404 there
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceFacts facts = reads.findFacts(tenantId, id).orElseThrow(() -> notFound());
        SalesInvoice row = invoiceRow(tenantId, id);
        var d = dispatches.findByTenantIdAndInvoiceId(tenantId, id).map(mapper::toDispatch).orElse(null);
        Map<String, String> kindLabels = lookups.options("invoice_charge_kind").stream().collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        List<WholesaleChargeResponse> charges = row.getCharges().stream().map(InvoiceCharge::getBilled).map(c -> mapper.toCharge(c, kindLabels.getOrDefault(c.kind(), c.kind()))).toList();
        boolean posted = "POSTED".equals(facts.getStatus());
        return new WholesaleInvoiceResponse(invoice, d, charges, einvoice(facts), combined(tenantId, id, invoice, facts), posted && permissions.has(DISPATCH));
    }

    // ------------------------------------------------------------------ dispatch (WHS-16)

    @Transactional
    public WholesaleDispatchResponse saveDispatch(UUID id, WholesaleDispatchRequest cmd, Long version) {
        permissions.require(SalesInvoiceService.VIEW); // the endpoint's own permission is on the controller
        UUID tenantId = TenantContext.requireTenantId();
        // Locked, so two people saving the first details go one after the other.
        SalesInvoice invoice = invoiceRows.findForUpdate(tenantId, id).filter(i -> i.getStatus() != SalesInvoiceStatus.DRAFT).orElseThrow(WholesaleInvoiceService::notFound);
        if (invoice.getStatus() != SalesInvoiceStatus.POSTED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_INVOICE_NOT_POSTED", "Dispatch details can be added to a posted invoice.");
        }
        InvoiceDispatch dispatch = dispatches.findByTenantIdAndInvoiceId(tenantId, id).orElse(null);
        if (dispatch != null && version == null) {
            throw new MarunthagamException(ErrorKind.VERSION_REQUIRED, "COMMON_PRECONDITION_REQUIRED", "Reload the page and try again.");
        }
        if (dispatch != null && version != dispatch.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String orderNo = SalesOrderRules.clean(cmd.orderNo());
        if (orderNo != null && orderNo.length() > 40) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_NO_INVALID", "The order number can be at most 40 characters.").setProperty("field", "orderNo");
        }
        if (cmd.orderDate() != null && cmd.orderDate().isAfter(invoice.getDocDate())) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_DATE_INVALID", "The order date can't be after the invoice date.").setProperty("field", "orderDate");
        }
        if (cmd.orderDate() != null && orderNo == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_ORDER_NO_INVALID", "Enter the order number as well, or leave the order date out.").setProperty("field", "orderNo");
        }
        String lr = DeliveryChallanRules.lrNo(cmd.lrNo());
        DeliveryChallanRules.checkLrDate(cmd.lrDate(), invoice.getDocDate());
        if (cmd.lrDate() != null && lr == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number as well, or leave the L.R. date out.").setProperty("field", "lrNo");
        }
        String vehicle = DeliveryChallanRules.vehicle(cmd.vehicleNo());
        String transporterName = SalesOrderRules.clean(cmd.transporterName());
        if (cmd.transporterId() != null) {
            TransporterRef t = transporters.find(tenantId, cmd.transporterId()).orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_TRANSPORTER_INVALID",
                    "This transporter doesn't exist.").setProperty("field", "transporterId"));
            if (!t.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_TRANSPORTER_INVALID", t.name() + " is not active. Choose another transporter.").setProperty("field", "transporterId");
            }
            transporterName = t.name();
        } else if (transporterName != null && transporterName.length() > 200) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_TRANSPORTER_INVALID", "The transporter name can be at most 200 characters.").setProperty("field", "transporterName");
        }
        if (cmd.cases() != null && (cmd.cases() < 1 || cmd.cases() > 100000)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_CASES_INVALID", "Enter the number of cases, 1 to 100000.").setProperty("field", "cases");
        }
        BigDecimal weight = null;
        if (cmd.weightKg() != null && !cmd.weightKg().isBlank()) {
            try {
                weight = new BigDecimal(cmd.weightKg().trim());
            } catch (NumberFormatException e) {
                weight = null;
            }
            if (weight == null || weight.signum() <= 0 || weight.scale() > 3 || weight.compareTo(new BigDecimal("999999.999")) > 0) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_WEIGHT_INVALID", "Enter the weight in kg, above 0 with up to 3 decimals.").setProperty("field", "weightKg");
            }
        }
        InvoiceDispatch saved = dispatch == null ? new InvoiceDispatch(invoice) : dispatch;
        saved.change(new InvoiceDispatch.Details(orderNo, cmd.orderDate(), lr, cmd.lrDate(), cmd.transporterId(), transporterName, vehicle, cmd.cases(), weight),
                TenantContext.userId().orElse(null), clock.instant());
        dispatches.saveAndFlush(saved);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Set the dispatch details of " + invoice.getDocNo()
                + (vehicle == null ? "" : ", vehicle " + vehicle) + (lr == null ? "" : ", L.R. " + lr)));
        return mapper.toDispatch(saved);
    }

    // ------------------------------------------------------------------ e-invoice (WHS-06)

    @Transactional
    public WholesaleEInvoiceResponse generateEInvoice(UUID id) {
        permissions.require(EINVOICE); // the bulk action comes here too
        UUID tenantId = TenantContext.requireTenantId();
        var invoice = invoices.get(id);
        InvoiceFacts f = reads.findFacts(tenantId, id).orElseThrow(() -> notFound());
        String why = blocker(f);
        if (why != null) {
            throw refusal(f, why);
        }
        List<String> missing = new ArrayList<>();
        if (blank(f.getSellerGstin())) {
            missing.add("your company's GSTIN");
        }
        if (blank(f.getSellerPin()) || blank(f.getSellerAddress())) {
            missing.add("your company's address and PIN");
        }
        if (blank(f.getBuyerPin()) || blank(f.getBuyerAddress())) {
            missing.add("the customer's address and PIN");
        }
        List<String> hsn = reads.findItemHsn(tenantId, id);
        if (hsn.stream().anyMatch(this::blank)) {
            missing.add("an HSN code on every medicine");
        }
        if (!missing.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_DATA_MISSING", "The e-invoice needs " + String.join(", ", missing) + ".");
        }
        EInvoiceProvider provider = providers.stream().filter(p -> p.code().equals(settings.option("einvoice.provider"))).findFirst().orElseThrow();
        String payload = payload(invoice, f, hsn);
        EInvoiceProvider.Receipt receipt = provider.generate(f.getSellerGstin(), f.getDocNo(), f.getFinancialYear(), payload);
        if (invoiceRows.saveEInvoice(tenantId, id, receipt.irn(), receipt.ackNo(), receipt.ackAt(), receipt.signedQr(), provider.code(), TenantContext.userId().orElseThrow(), clock.instant()) == 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_ALREADY_MADE", "This invoice already has an IRN.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Made the e-invoice of " + f.getDocNo() + " (" + provider.code() + "), IRN " + receipt.irn().substring(0, 8) + "..."));
        return einvoice(reads.findFacts(tenantId, id).orElseThrow());
    }

    /**
     * Cancels the IRN through the provider that issued it. The bill stays posted (a credit note takes the sale back) and keeps the IRN: the portal does
     * not take the same number again. Refused after the portal's window and while a live e-way bill hangs on the invoice (R-77).
     */
    @Transactional
    public WholesaleEInvoiceResponse cancelEInvoice(UUID id, EInvoiceCancelRequest in) {
        String reasonCode = in.reason();
        String remark = in.remark();
        UUID tenantId = TenantContext.requireTenantId();
        invoices.get(id);
        InvoiceFacts f = reads.findFacts(tenantId, id).orElseThrow(() -> notFound());
        if (f.getIrn() == null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_NOT_MADE", "This invoice has no e-invoice to cancel.");
        }
        if (f.getCancelledAt() != null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_CANCELLED", "This e-invoice is already cancelled.");
        }
        if (cancelReasons().stream().noneMatch(r -> r.code().equals(reasonCode))) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_CANCEL_REASON_INVALID", "Choose why it is cancelled.").setProperty("field", "reason");
        }
        String why = remark == null ? "" : remark.strip();
        if (why.isEmpty() || why.length() > CANCEL_REMARK_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_CANCEL_REMARK_INVALID", "Write a short note of up to " + CANCEL_REMARK_MAX + " characters.").setProperty("field", "remark");
        }
        if (f.getAckAt() == null || !clock.instant().isBefore(cancelUntil(f))) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_CANCEL_TOO_LATE", "The portal takes a cancellation only within " + gsp.cancelWindow().toHours() + " hours. Make a credit note instead.");
        }
        if (f.getLiveEwayBill()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_HAS_EWAY_BILL", "Cancel the e-way bill of this invoice first.");
        }
        EInvoiceProvider provider = providers.stream().filter(p -> p.code().equals(f.getProvider())).findFirst()
                .orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_PROVIDER_NOT_SET", "The provider that made this e-invoice is not set up."));
        Instant at = provider.cancel(f.getIrn(), reasonCode, why);
        if (invoiceRows.cancelEInvoice(tenantId, id, f.getIrn(), at, reasonCode, why, TenantContext.userId().orElseThrow(), clock.instant()) == 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_CANCELLED", "This e-invoice is already cancelled.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Cancelled the e-invoice of " + f.getDocNo() + " (" + reasonCode + ")"));
        return einvoice(reads.findFacts(tenantId, id).orElseThrow());
    }

    private Instant cancelUntil(InvoiceFacts f) {
        return f.getAckAt().plus(gsp.cancelWindow());
    }

    private List<EInvoiceCancelReasonResponse> cancelReasons() {
        return lookups.options("einvoice_cancel_reason").stream().map(mapper::toCancelReason).toList();
    }

    private WholesaleEInvoiceResponse einvoice(InvoiceFacts f) {
        boolean enabled = settings.flag("einvoice.enabled");
        boolean applicable = settings.number("einvoice.turnover_crore") > settings.number("einvoice.threshold_crore");
        String why = blocker(f);
        boolean canCancel = f.getIrn() != null && f.getCancelledAt() == null && f.getAckAt() != null && clock.instant().isBefore(cancelUntil(f)) && permissions.has(EINVOICE);
        return new WholesaleEInvoiceResponse(applicable, enabled, settings.option("einvoice.provider"), f.getIrn(), f.getAckNo(), f.getAckAt(), f.getSignedQr(), f.getProvider(), why == null && permissions.has(EINVOICE), why,
                f.getCancelledAt(), f.getCancelRemark(), canCancel, canCancel ? cancelUntil(f) : null, canCancel ? cancelReasons() : List.of());
    }

    /** Why an e-invoice can't be made now, or null. */
    private String blocker(InvoiceFacts f) {
        if (f.getCancelledAt() != null) {
            return "The e-invoice of this bill was cancelled, and the portal does not take the same number again.";
        }
        if (f.getIrn() != null) {
            return "This invoice already has an IRN.";
        }
        if (!"POSTED".equals(f.getStatus())) {
            return "Only a posted invoice can have an e-invoice.";
        }
        if (f.getBillOfSupply()) {
            return "A bill of supply has no GST, so it needs no e-invoice.";
        }
        if (blank(f.getBuyerGstin())) {
            return "E-invoices are for sales to registered customers; this customer has no GSTIN.";
        }
        if (!settings.flag("einvoice.enabled")) {
            return "E-invoicing is switched off in Settings.";
        }
        if (providers.stream().noneMatch(p -> p.code().equals(settings.option("einvoice.provider")))) {
            return "No e-invoice provider is set up in Settings.";
        }
        return null;
    }

    private MarunthagamException refusal(InvoiceFacts f, String why) {
        if (f.getCancelledAt() != null) {
            return new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_CANCELLED", why);
        }
        if (f.getIrn() != null) {
            return new MarunthagamException(ErrorKind.CONFLICT, "EINVOICE_ALREADY_MADE", why);
        }
        if (!"POSTED".equals(f.getStatus())) {
            return new MarunthagamException(ErrorKind.CONFLICT, "SALES_INVOICE_NOT_POSTED", why);
        }
        if (f.getBillOfSupply()) {
            return new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_BILL_OF_SUPPLY", why);
        }
        if (blank(f.getBuyerGstin())) {
            return new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_BUYER_NOT_REGISTERED", why);
        }
        if (!settings.flag("einvoice.enabled")) {
            return new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_NOT_ENABLED", why);
        }
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "EINVOICE_PROVIDER_NOT_SET", why);
    }

    /** The invoice as the e-invoice schema (INV-01, version 1.1) wants it: transaction, document, seller, buyer, items and values. */
    private String payload(SalesInvoiceDetailResponse inv, InvoiceFacts f, List<String> hsn) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Version", "1.1");
        root.put("TranDtls", Map.of("TaxSch", "GST", "SupTyp", "B2B", "RegRev", "N", "IgstOnIntra", "N"));
        root.put("DocDtls", Map.of("Typ", "INV", "No", f.getDocNo(), "Dt", f.getDocDate().format(IRP_DATE)));
        root.put("SellerDtls", party(f.getSellerGstin(), f.getSellerName(), f.getSellerAddress(), f.getSellerCity(), f.getSellerPin(), f.getSellerState(), false));
        root.put("BuyerDtls", party(f.getBuyerGstin(), f.getBuyerName(), f.getBuyerAddress(), f.getBuyerCity(), f.getBuyerPin(), f.getBuyerState(), true));
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i < inv.lines().size(); i++) {
            var l = inv.lines().get(i);
            Map<String, Object> it = new LinkedHashMap<>();
            it.put("SlNo", String.valueOf(i + 1));
            it.put("PrdDesc", l.itemName());
            it.put("IsServc", "N");
            it.put("HsnCd", hsn.get(i));
            it.put("Qty", num(l.qty()));
            it.put("Unit", "NOS");
            it.put("UnitPrice", num(l.rate()));
            it.put("Discount", num(l.discount()));
            it.put("AssAmt", num(l.taxable()));
            it.put("GstRt", num(l.gstRate()));
            it.put("CgstAmt", num(l.cgst()));
            it.put("SgstAmt", num(l.sgst()));
            it.put("IgstAmt", num(l.igst()));
            it.put("TotItemVal", num(l.lineTotal()));
            items.add(it);
        }
        root.put("ItemList", items);
        Map<String, Object> val = new LinkedHashMap<>();
        val.put("AssVal", num(inv.totals().taxable()));
        val.put("CgstVal", num(inv.totals().cgst()));
        val.put("SgstVal", num(inv.totals().sgst()));
        val.put("IgstVal", num(inv.totals().igst()));
        val.put("Discount", num(inv.totals().discount()));
        val.put("OthChrg", f.getChargesTotal());
        val.put("RndOffAmt", num(inv.totals().roundOff()));
        val.put("TotInvVal", f.getGrandTotal());
        root.put("ValDtls", val);
        return Json.write(root);
    }

    private static Map<String, Object> party(String gstin, String name, String address, String city, String pin, String state, boolean buyer) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Gstin", gstin);
        m.put("LglNm", name);
        if (buyer) {
            m.put("Pos", state);
        }
        m.put("Addr1", address);
        m.put("Loc", city);
        m.put("Pin", pin);
        m.put("Stcd", state);
        return m;
    }

    // ------------------------------------------------------------------ combined distributor bill (WHS-15)

    private CombinedBillResponse combined(UUID tenantId, UUID id, SalesInvoiceDetailResponse inv, InvoiceFacts f) {
        Set<Integer> replacement = invoiceRow(tenantId, id).getLines().stream().filter(l -> l.getTerms().replacement()).map(SalesLine::getLineNo).collect(Collectors.toSet());
        BigDecimal saleTax = BigDecimal.ZERO;
        BigDecimal saleTaxable = BigDecimal.ZERO;
        BigDecimal saleTotal = BigDecimal.ZERO;
        BigDecimal repTax = BigDecimal.ZERO;
        BigDecimal repTaxable = BigDecimal.ZERO;
        BigDecimal repTotal = BigDecimal.ZERO;
        for (var l : inv.lines()) {
            BigDecimal taxable = new BigDecimal(l.taxable());
            BigDecimal total = new BigDecimal(l.lineTotal());
            BigDecimal tax = total.subtract(taxable);
            if (replacement.contains(l.lineNo())) {
                repTaxable = repTaxable.add(taxable);
                repTax = repTax.add(tax);
                repTotal = repTotal.add(total);
            } else {
                saleTaxable = saleTaxable.add(taxable);
                saleTax = saleTax.add(tax);
                saleTotal = saleTotal.add(total);
            }
        }
        Set<String> breakage = Set.copyOf(properties.breakageExpiryReasons());
        List<CombinedBillDocumentResponse> salesReturns = new ArrayList<>();
        List<CombinedBillDocumentResponse> breakageReturns = new ArrayList<>();
        BigDecimal[] sr = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        BigDecimal[] br = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        for (var c : reads.findCreditNotes(tenantId, id)) {
            boolean isBreakage = c.getReasonCode() != null && breakage.contains(c.getReasonCode());
            (isBreakage ? breakageReturns : salesReturns).add(mapper.toDocument(c));
            BigDecimal[] acc = isBreakage ? br : sr;
            acc[0] = acc[0].add(c.getTaxable());
            acc[1] = acc[1].add(c.getTax());
            acc[2] = acc[2].add(c.getTotal());
        }
        List<CombinedBillSectionResponse> sections = List.of(
                new CombinedBillSectionResponse("SALE", "Sales", 1, List.of(new CombinedBillDocumentResponse(inv.docNo(), inv.docDate(), money(saleTaxable), money(saleTax), money(saleTotal))), money(saleTaxable), money(saleTax), money(saleTotal)),
                new CombinedBillSectionResponse("SALES_RETURN", "Less sales return", -1, salesReturns, money(sr[0]), money(sr[1]), money(sr[2])),
                new CombinedBillSectionResponse("BRK_EXP_RETURN", "Less breakage / expiry return", -1, breakageReturns, money(br[0]), money(br[1]), money(br[2])),
                new CombinedBillSectionResponse("REPLACEMENT", "Add replacement", 1, List.of(), money(repTaxable), money(repTax), money(repTotal)));
        BigDecimal charges = f.getChargesTotal();
        BigDecimal chargesGst = f.getChargesGst();
        BigDecimal grand = f.getGrandTotal();
        BigDecimal other = grand.subtract(saleTotal).subtract(repTotal).subtract(charges).subtract(chargesGst);
        BigDecimal net = grand.subtract(sr[2]).subtract(br[2]);
        return new CombinedBillResponse(sections, money(charges), money(chargesGst), money(other), money(net));
    }

    // ------------------------------------------------------------------ helpers

    private SalesInvoice invoiceRow(UUID tenantId, UUID id) {
        return invoiceRows.findByTenantIdAndIdAndStatusNot(tenantId, id, SalesInvoiceStatus.DRAFT).orElseThrow(WholesaleInvoiceService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
    }

    private boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static BigDecimal num(String text) {
        return new BigDecimal(text);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** A tiny JSON writer for the e-invoice payload: strings (escaped), numbers, maps and lists. */
    private static final class Json {
        static String write(Object o) {
            StringBuilder sb = new StringBuilder();
            put(sb, o);
            return sb.toString();
        }

        private static void put(StringBuilder sb, Object o) {
            if (o == null) {
                sb.append("null");
            } else if (o instanceof Map<?, ?> m) {
                sb.append('{');
                boolean first = true;
                for (var e : m.entrySet()) {
                    if (!first) {
                        sb.append(',');
                    }
                    first = false;
                    put(sb, String.valueOf(e.getKey()));
                    sb.append(':');
                    put(sb, e.getValue());
                }
                sb.append('}');
            } else if (o instanceof List<?> l) {
                sb.append('[');
                for (int i = 0; i < l.size(); i++) {
                    if (i > 0) {
                        sb.append(',');
                    }
                    put(sb, l.get(i));
                }
                sb.append(']');
            } else if (o instanceof BigDecimal b) {
                sb.append(b.toPlainString());
            } else {
                sb.append('"');
                for (char c : String.valueOf(o).toCharArray()) {
                    switch (c) {
                        case '"' -> sb.append("\\\"");
                        case '\\' -> sb.append("\\\\");
                        case '\n' -> sb.append("\\n");
                        case '\r' -> sb.append("\\r");
                        case '\t' -> sb.append("\\t");
                        default -> {
                            if (c < 0x20) {
                                sb.append(String.format("\\u%04x", (int) c));
                            } else {
                                sb.append(c);
                            }
                        }
                    }
                }
                sb.append('"');
            }
        }
    }
}
