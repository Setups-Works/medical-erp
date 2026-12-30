package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore.Facts;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    @Schema(name = "WholesaleDispatch")
    public record DispatchView(String orderNo, LocalDate orderDate, String lrNo, LocalDate lrDate, UUID transporterId, String transporterName, String vehicleNo, Integer cases, String weightKg, long version) {
    }

    @Schema(name = "WholesaleCharge")
    public record ChargeView(String kind, String label, String amount, String gstRate, String gstAmount) {
    }

    @Schema(name = "WholesaleEInvoice")
    public record EInvoiceView(boolean applicable, boolean enabled, String provider, String irn, String ackNo, java.time.Instant ackAt, String signedQr, String issuedBy, boolean canGenerate, String reason,
            java.time.Instant cancelledAt, String cancelReason, boolean canCancel, java.time.Instant cancelUntil, List<ReasonOption> cancelReasons) {
    }

    @Schema(name = "EInvoiceCancelReason")
    public record ReasonOption(String code, String label) {
    }

    @Schema(name = "CombinedBillDocument")
    public record DocumentLine(String docNo, LocalDate date, String taxable, String tax, String total) {
    }

    @Schema(name = "CombinedBillSection")
    public record SectionView(String section, String label, int sign, List<DocumentLine> documents, String taxable, String tax, String total) {
    }

    @Schema(name = "CombinedBill")
    public record CombinedView(List<SectionView> sections, String charges, String chargesGst, String other, String netPayable) {
    }

    @Schema(name = "WholesaleInvoice")
    public record InvoiceView(SalesInvoiceService.InvoiceDetail invoice, DispatchView dispatch, List<ChargeView> charges, EInvoiceView einvoice, CombinedView combined, boolean canDispatch) {
    }

    public record DispatchCommand(String orderNo, LocalDate orderDate, String lrNo, LocalDate lrDate, UUID transporterId, String transporterName, String vehicleNo, Integer cases, String weightKg) {
    }

    private final WholesaleInvoiceStore store;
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

    WholesaleInvoiceService(WholesaleInvoiceStore store, SalesInvoiceService invoices, WholesaleInvoiceProperties properties, GspProperties gsp, TransporterDirectory transporters, LookupLists lookups, SettingsFacade settings,
            List<EInvoiceProvider> providers, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.store = store;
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

    @Schema(name = "WholesaleInvoiceOptions")
    public record Options(List<KindOption> chargeKinds, String chargesGst) {
    }

    @Schema(name = "WholesaleChargeKind")
    public record KindOption(String code, String label) {
    }

    /** What the invoice form needs: the kinds of additional charge and how GST is treated on them (the setting billing.charges_gst). */
    @Transactional(readOnly = true)
    public Options options() {
        permissions.require("sales.invoice.view");
        return new Options(lookups.options("invoice_charge_kind").stream().map(o -> new KindOption(o.code(), o.label())).toList(), settings.option("billing.charges_gst"));
    }

    @Transactional(readOnly = true)
    public InvoiceView get(UUID id) {
        var invoice = invoices.get(id); // needs sales.invoice.view; a draft or another business's invoice is a 404 there
        UUID tenantId = TenantContext.requireTenantId();
        Facts facts = store.facts(tenantId, id).orElseThrow(() -> notFound());
        var d = store.dispatch(tenantId, id).map(x -> new DispatchView(x.orderNo(), x.orderDate(), x.lrNo(), x.lrDate(), x.transporterId(), x.transporterName(), x.vehicleNo(), x.cases(), x.weightKg() == null ? null : x.weightKg().stripTrailingZeros().toPlainString(), x.version())).orElse(null);
        Map<String, String> kindLabels = lookups.options("invoice_charge_kind").stream().collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        List<ChargeView> charges = store.charges(tenantId, id).stream().map(c -> new ChargeView(c.kind(), kindLabels.getOrDefault(c.kind(), c.kind()), money(c.amount()), c.gstRate().stripTrailingZeros().toPlainString(), money(c.gstAmount()))).toList();
        boolean posted = "POSTED".equals(facts.status());
        return new InvoiceView(invoice, d, charges, einvoice(facts), combined(tenantId, id, invoice, facts), posted && permissions.has(DISPATCH));
    }

    // ------------------------------------------------------------------ dispatch (WHS-16)

    @Transactional
    public DispatchView saveDispatch(UUID id, DispatchCommand cmd, String ifMatch) {
        permissions.require(DISPATCH);
        UUID tenantId = TenantContext.requireTenantId();
        invoices.get(id);
        Facts facts = store.facts(tenantId, id).orElseThrow(() -> notFound());
        if (!"POSTED".equals(facts.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_INVOICE_NOT_POSTED", "Dispatch details can be added to a posted invoice.");
        }
        var existing = store.dispatch(tenantId, id).orElse(null);
        if (existing != null && Versions.fromIfMatch(ifMatch) != existing.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String orderNo = SalesOrderRules.clean(cmd.orderNo());
        if (orderNo != null && orderNo.length() > 40) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_ORDER_NO_INVALID", "The order number can be at most 40 characters.").setProperty("field", "orderNo");
        }
        if (cmd.orderDate() != null && cmd.orderDate().isAfter(facts.docDate())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_ORDER_DATE_INVALID", "The order date can't be after the invoice date.").setProperty("field", "orderDate");
        }
        if (cmd.orderDate() != null && orderNo == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_ORDER_NO_INVALID", "Enter the order number as well, or leave the order date out.").setProperty("field", "orderNo");
        }
        String lr = DeliveryChallanRules.lrNo(cmd.lrNo());
        DeliveryChallanRules.checkLrDate(cmd.lrDate(), facts.docDate());
        if (cmd.lrDate() != null && lr == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number as well, or leave the L.R. date out.").setProperty("field", "lrNo");
        }
        String vehicle = DeliveryChallanRules.vehicle(cmd.vehicleNo());
        String transporterName = SalesOrderRules.clean(cmd.transporterName());
        if (cmd.transporterId() != null) {
            TransporterRef t = transporters.find(tenantId, cmd.transporterId()).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_TRANSPORTER_INVALID",
                    "This transporter doesn't exist.").setProperty("field", "transporterId"));
            if (!t.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_TRANSPORTER_INVALID", t.name() + " is not active. Choose another transporter.").setProperty("field", "transporterId");
            }
            transporterName = t.name();
        } else if (transporterName != null && transporterName.length() > 200) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_TRANSPORTER_INVALID", "The transporter name can be at most 200 characters.").setProperty("field", "transporterName");
        }
        if (cmd.cases() != null && (cmd.cases() < 1 || cmd.cases() > 100000)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_CASES_INVALID", "Enter the number of cases, 1 to 100000.").setProperty("field", "cases");
        }
        BigDecimal weight = null;
        if (cmd.weightKg() != null && !cmd.weightKg().isBlank()) {
            try {
                weight = new BigDecimal(cmd.weightKg().trim());
            } catch (NumberFormatException e) {
                weight = null;
            }
            if (weight == null || weight.signum() <= 0 || weight.scale() > 3 || weight.compareTo(new BigDecimal("999999.999")) > 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_WEIGHT_INVALID", "Enter the weight in kg, above 0 with up to 3 decimals.").setProperty("field", "weightKg");
            }
        }
        var saved = new WholesaleInvoiceStore.Dispatch(orderNo, cmd.orderDate(), lr, cmd.lrDate(), cmd.transporterId(), transporterName, vehicle, cmd.cases(), weight, 0);
        store.saveDispatch(tenantId, id, saved, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Set the dispatch details of " + facts.docNo()
                + (vehicle == null ? "" : ", vehicle " + vehicle) + (lr == null ? "" : ", L.R. " + lr)));
        var d = store.dispatch(tenantId, id).orElseThrow();
        return new DispatchView(d.orderNo(), d.orderDate(), d.lrNo(), d.lrDate(), d.transporterId(), d.transporterName(), d.vehicleNo(), d.cases(), d.weightKg() == null ? null : d.weightKg().stripTrailingZeros().toPlainString(), d.version());
    }

    // ------------------------------------------------------------------ e-invoice (WHS-06)

    @Transactional
    public EInvoiceView generateEInvoice(UUID id) {
        permissions.require(EINVOICE);
        UUID tenantId = TenantContext.requireTenantId();
        var invoice = invoices.get(id);
        Facts f = store.facts(tenantId, id).orElseThrow(() -> notFound());
        String why = blocker(f);
        if (why != null) {
            throw refusal(f, why);
        }
        List<String> missing = new ArrayList<>();
        if (blank(f.sellerGstin())) {
            missing.add("your company's GSTIN");
        }
        if (blank(f.sellerPin()) || blank(f.sellerAddress())) {
            missing.add("your company's address and PIN");
        }
        if (blank(f.buyerPin()) || blank(f.buyerAddress())) {
            missing.add("the customer's address and PIN");
        }
        List<String> hsn = store.itemHsn(tenantId, id);
        if (hsn.stream().anyMatch(this::blank)) {
            missing.add("an HSN code on every medicine");
        }
        if (!missing.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_DATA_MISSING", "The e-invoice needs " + String.join(", ", missing) + ".");
        }
        EInvoiceProvider provider = providers.stream().filter(p -> p.code().equals(settings.option("einvoice.provider"))).findFirst().orElseThrow();
        String payload = payload(invoice, f, hsn);
        EInvoiceProvider.Receipt receipt = provider.generate(f.sellerGstin(), f.docNo(), f.financialYear(), payload);
        if (!store.saveEinvoice(tenantId, id, receipt.irn(), receipt.ackNo(), receipt.ackAt(), receipt.signedQr(), provider.code(), TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_ALREADY_MADE", "This invoice already has an IRN.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Made the e-invoice of " + f.docNo() + " (" + provider.code() + "), IRN " + receipt.irn().substring(0, 8) + "..."));
        return einvoice(store.facts(tenantId, id).orElseThrow());
    }

    /**
     * Cancels the IRN through the provider that issued it. The bill stays posted (a credit note takes the sale back) and keeps the IRN: the portal does
     * not take the same number again. Refused after the portal's window and while a live e-way bill hangs on the invoice (R-77).
     */
    @Transactional
    public EInvoiceView cancelEInvoice(UUID id, String reasonCode, String remark) {
        permissions.require(EINVOICE);
        UUID tenantId = TenantContext.requireTenantId();
        invoices.get(id);
        Facts f = store.facts(tenantId, id).orElseThrow(() -> notFound());
        if (f.irn() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_NOT_MADE", "This invoice has no e-invoice to cancel.");
        }
        if (f.cancelledAt() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_CANCELLED", "This e-invoice is already cancelled.");
        }
        if (cancelReasons().stream().noneMatch(r -> r.code().equals(reasonCode))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_CANCEL_REASON_INVALID", "Choose why it is cancelled.").setProperty("field", "reason");
        }
        String why = remark == null ? "" : remark.strip();
        if (why.isEmpty() || why.length() > CANCEL_REMARK_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_CANCEL_REMARK_INVALID", "Write a short note of up to " + CANCEL_REMARK_MAX + " characters.").setProperty("field", "remark");
        }
        if (f.ackAt() == null || !clock.instant().isBefore(cancelUntil(f))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_CANCEL_TOO_LATE", "The portal takes a cancellation only within " + gsp.cancelWindow().toHours() + " hours. Make a credit note instead.");
        }
        if (f.liveEwayBill()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_HAS_EWAY_BILL", "Cancel the e-way bill of this invoice first.");
        }
        EInvoiceProvider provider = providers.stream().filter(p -> p.code().equals(f.provider())).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_PROVIDER_NOT_SET", "The provider that made this e-invoice is not set up."));
        java.time.Instant at = provider.cancel(f.irn(), reasonCode, why);
        if (!store.cancelEinvoice(tenantId, id, f.irn(), at, reasonCode, why, TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_CANCELLED", "This e-invoice is already cancelled.");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_INVOICE, id, "Cancelled the e-invoice of " + f.docNo() + " (" + reasonCode + ")"));
        return einvoice(store.facts(tenantId, id).orElseThrow());
    }

    private java.time.Instant cancelUntil(Facts f) {
        return f.ackAt().plus(gsp.cancelWindow());
    }

    private List<ReasonOption> cancelReasons() {
        return lookups.options("einvoice_cancel_reason").stream().map(o -> new ReasonOption(o.code(), o.label())).toList();
    }

    private EInvoiceView einvoice(Facts f) {
        boolean enabled = settings.flag("einvoice.enabled");
        boolean applicable = settings.number("einvoice.turnover_crore") > settings.number("einvoice.threshold_crore");
        String why = blocker(f);
        boolean canCancel = f.irn() != null && f.cancelledAt() == null && f.ackAt() != null && clock.instant().isBefore(cancelUntil(f)) && permissions.has(EINVOICE);
        return new EInvoiceView(applicable, enabled, settings.option("einvoice.provider"), f.irn(), f.ackNo(), f.ackAt(), f.signedQr(), f.provider(), why == null && permissions.has(EINVOICE), why,
                f.cancelledAt(), f.cancelRemark(), canCancel, canCancel ? cancelUntil(f) : null, canCancel ? cancelReasons() : List.of());
    }

    /** Why an e-invoice can't be made now, or null. */
    private String blocker(Facts f) {
        if (f.cancelledAt() != null) {
            return "The e-invoice of this bill was cancelled, and the portal does not take the same number again.";
        }
        if (f.irn() != null) {
            return "This invoice already has an IRN.";
        }
        if (!"POSTED".equals(f.status())) {
            return "Only a posted invoice can have an e-invoice.";
        }
        if (f.billOfSupply()) {
            return "A bill of supply has no GST, so it needs no e-invoice.";
        }
        if (blank(f.buyerGstin())) {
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

    private MarunthagamException refusal(Facts f, String why) {
        if (f.cancelledAt() != null) {
            return new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_CANCELLED", why);
        }
        if (f.irn() != null) {
            return new MarunthagamException(HttpStatus.CONFLICT, "EINVOICE_ALREADY_MADE", why);
        }
        if (!"POSTED".equals(f.status())) {
            return new MarunthagamException(HttpStatus.CONFLICT, "SALES_INVOICE_NOT_POSTED", why);
        }
        if (f.billOfSupply()) {
            return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_BILL_OF_SUPPLY", why);
        }
        if (blank(f.buyerGstin())) {
            return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_BUYER_NOT_REGISTERED", why);
        }
        if (!settings.flag("einvoice.enabled")) {
            return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_NOT_ENABLED", why);
        }
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "EINVOICE_PROVIDER_NOT_SET", why);
    }

    /** The invoice as the e-invoice schema (INV-01, version 1.1) wants it: transaction, document, seller, buyer, items and values. */
    private String payload(SalesInvoiceService.InvoiceDetail inv, Facts f, List<String> hsn) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("Version", "1.1");
        root.put("TranDtls", Map.of("TaxSch", "GST", "SupTyp", "B2B", "RegRev", "N", "IgstOnIntra", "N"));
        root.put("DocDtls", Map.of("Typ", "INV", "No", f.docNo(), "Dt", f.docDate().format(IRP_DATE)));
        root.put("SellerDtls", party(f.sellerGstin(), f.sellerName(), f.sellerAddress(), f.sellerCity(), f.sellerPin(), f.sellerState(), false));
        root.put("BuyerDtls", party(f.buyerGstin(), f.buyerName(), f.buyerAddress(), f.buyerCity(), f.buyerPin(), f.buyerState(), true));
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
        val.put("OthChrg", f.chargesTotal());
        val.put("RndOffAmt", num(inv.totals().roundOff()));
        val.put("TotInvVal", f.grandTotal());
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

    private CombinedView combined(UUID tenantId, UUID id, SalesInvoiceService.InvoiceDetail inv, Facts f) {
        Set<Integer> replacement = store.replacementLines(tenantId, id);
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
        List<DocumentLine> salesReturns = new ArrayList<>();
        List<DocumentLine> breakageReturns = new ArrayList<>();
        BigDecimal[] sr = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        BigDecimal[] br = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        for (var c : store.creditNotes(tenantId, id)) {
            boolean isBreakage = c.reasonCode() != null && breakage.contains(c.reasonCode());
            (isBreakage ? breakageReturns : salesReturns).add(new DocumentLine(c.docNo(), c.date(), money(c.taxable()), money(c.tax()), money(c.total())));
            BigDecimal[] acc = isBreakage ? br : sr;
            acc[0] = acc[0].add(c.taxable());
            acc[1] = acc[1].add(c.tax());
            acc[2] = acc[2].add(c.total());
        }
        List<SectionView> sections = List.of(
                new SectionView("SALE", "Sales", 1, List.of(new DocumentLine(inv.docNo(), inv.docDate(), money(saleTaxable), money(saleTax), money(saleTotal))), money(saleTaxable), money(saleTax), money(saleTotal)),
                new SectionView("SALES_RETURN", "Less sales return", -1, salesReturns, money(sr[0]), money(sr[1]), money(sr[2])),
                new SectionView("BRK_EXP_RETURN", "Less breakage / expiry return", -1, breakageReturns, money(br[0]), money(br[1]), money(br[2])),
                new SectionView("REPLACEMENT", "Add replacement", 1, List.of(), money(repTaxable), money(repTax), money(repTotal)));
        BigDecimal charges = f.chargesTotal();
        BigDecimal chargesGst = f.chargesGst();
        BigDecimal grand = f.grandTotal();
        BigDecimal other = grand.subtract(saleTotal).subtract(repTotal).subtract(charges).subtract(chargesGst);
        BigDecimal net = grand.subtract(sr[2]).subtract(br[2]);
        return new CombinedView(sections, money(charges), money(chargesGst), money(other), money(net));
    }

    // ------------------------------------------------------------------ helpers

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist.");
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
