package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.GstCalculator.PriceMode;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems.Item;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.pricing.api.DiscountLimit;
import com.setupsworks.marunthagam.modules.pricing.api.Margin;
import com.setupsworks.marunthagam.modules.pricing.api.Offers;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.DoctorRef;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.Warning;
import com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.domain.CardTerminal;
import com.setupsworks.marunthagam.modules.sales.domain.CounterChoices;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.domain.PosMaths;
import com.setupsworks.marunthagam.modules.sales.domain.ServiceItem;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalRepository;
import com.setupsworks.marunthagam.modules.sales.repository.PosBillStore;
import com.setupsworks.marunthagam.modules.sales.repository.SellerTaxStore.SellerTax;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counter billing (/sales/pos): find a medicine and its batches, price the bill, post it. One transaction posts the
 * invoice, its payments, the SALE stock movements and the audit entry; the price comes from the batch, never from the
 * screen, and a posted bill is never changed.
 */
@Service
public class PosBillService {

    public static final String CREATE = "sales.bill.create";
    public static final String FEFO_OVERRIDE = "sales.bill.fefo-override";
    public static final String CONVERT = "sales.bill.convert";
    public static final String MARGIN = "sales.bill.margin";
    public static final String CONFIRM_SAFETY = "sales.safety.acknowledge";
    static final String SAFETY_OFF = "OFF";
    private static final int FOUND_MAX = 20;
    /** Shorter words match too much to be a typing mistake. */
    private static final int SIMILAR_MIN = 4;
    private static final String SERIES = "INV";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_LINES = 100;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final BigDecimal ROUNDING_SLACK = new BigDecimal("0.001");

    private final PosBillStore store;
    private final BillingItems items;
    private final SaleStock stock;
    private final TaxRateDirectory taxRates;
    private final DiscountLimit discounts;
    private final ApprovalGate approvals;
    private final PrescriptionCheck prescriptions;
    private final CustomerLookup customers;
    private final CreditGate credit;
    private final CustomerDues dues;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final LookupLists lookups;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final com.setupsworks.marunthagam.modules.inventory.api.StockReservations reservations;
    private final DispensingFacts facts;
    private final ServiceItemRepository serviceItems;

    private final com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade tenants;
    private final Offers offers;
    private final GiftVoucherService giftVouchers;
    private final BluetoothPrinterProperties printer;

    private final SellerTaxes sellerTax;
    private final ProhibitedStock prohibited;
    private final CardTerminalRepository terminals;
    private final com.setupsworks.marunthagam.modules.notification.api.AlertRecipients recipients;
    private final InAppNotifier notifier;

    PosBillService(PosBillStore store, BillingItems items, SaleStock stock, TaxRateDirectory taxRates,
            DiscountLimit discounts, ApprovalGate approvals, PrescriptionCheck prescriptions, CustomerLookup customers, CreditGate credit, CustomerDues dues,
            BranchDirectory branches, BranchAccess branchAccess, BranchFiscalYear years, NumberSeriesFacade numbers,
            SettingsFacade settings, LookupLists lookups, PermissionChecker permissions, AuditRecorder audit,
            Clock clock,
            ApplicationEventPublisher events, com.setupsworks.marunthagam.modules.inventory.api.StockReservations reservations,
            DispensingFacts facts, ServiceItemRepository serviceItems,
            com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade tenants, Offers offers, GiftVoucherService giftVouchers,
            BluetoothPrinterProperties printer, SellerTaxes sellerTax, ProhibitedStock prohibited,
            CardTerminalRepository terminals, com.setupsworks.marunthagam.modules.notification.api.AlertRecipients recipients,
            InAppNotifier notifier) {
        this.recipients = recipients;
        this.notifier = notifier;
        this.terminals = terminals;
        this.prohibited = prohibited;
        this.sellerTax = sellerTax;
        this.printer = printer;
        this.offers = offers;
        this.giftVouchers = giftVouchers;
        this.tenants = tenants;
        this.store = store;
        this.items = items;
        this.stock = stock;
        this.taxRates = taxRates;
        this.discounts = discounts;
        this.approvals = approvals;
        this.prescriptions = prescriptions;
        this.customers = customers;
        this.credit = credit;
        this.dues = dues;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.lookups = lookups;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
        this.reservations = reservations;
        this.facts = facts;
        this.serviceItems = serviceItems;
    }

    // ------------------------------------------------------------------ shapes (amounts and quantities as text)

    public record PosOption(String code, String label) {
    }

    public record PosOptions(List<PosOption> branches, List<PosOption> tenders, boolean looseSale, boolean fefoOverride,
            String maxDiscountPct, String upiId, List<PosOption> genders, boolean convert, boolean manageServices,
            String safetyMode, boolean confirmSafety, String upiName, String healthConsent, BluetoothPrinterProperties bluetoothPrinter, List<PosPharmacist> pharmacists, UUID myPharmacistId,
            List<PosCardTerminal> cardTerminals) {
    }

    /** A card machine in use at the branch. */
    public record PosCardTerminal(UUID id, String name, UUID branchId) {
    }

    /** {@code branchId} null = works at every branch. */
    public record PosPharmacist(UUID id, String name, String regNo, UUID branchId) {
    }

    /** {@code suggestedDiscountPct}: set when the batch is close to expiry and the business offers a discount on it (MKT-07). */
    public record PosBatch(UUID id, String batchNo, LocalDate expiryDate, String mrp, String rate, String onHandQty,
            String suggestedDiscountPct) {
    }

    /**
     * {@code marginPct}: of the first-expiry batch, only for a person who may see margins and only among substitutes.
     * {@code blockedReason}: set when the whole medicine is on the banned and recalled list, so the counter says why
     * nothing can be sold instead of "no stock".
     */
    public record PosItem(UUID id, String code, String name, String genericName, String composition,
            String manufacturerName, String packLabel, String unitsPerPack, String hsnCode, String schedule,
            String gstRate, boolean discontinued, boolean barcodeMatch, List<PosBatch> batches, String marginPct,
            String blockedReason, @Schema(description = "Rack it is kept on at this branch") String rack) {

        PosItem on(String place) {
            return place == null ? this : new PosItem(id, code, name, genericName, composition, manufacturerName, packLabel, unitsPerPack, hsnCode, schedule,
                    gstRate, discontinued, barcodeMatch, batches, marginPct, blockedReason, place);
        }

        PosItem blocked(String reason) {
            return new PosItem(id, code, name, genericName, composition, manufacturerName, packLabel, unitsPerPack, hsnCode, schedule,
                    gstRate, discontinued, barcodeMatch, batches, marginPct, reason, rack);
        }
    }

    /** One component of a bundle: how many packs go in one kit and the medicine with its sellable batches (CAT-26). */
    public record PosBundlePart(String qty, PosItem item) {
    }

    /** A bundle / kit found by name, code or barcode. Adding it to the bill adds one line per component, so stock comes off the components. {@code sellable}: every component has stock here. */
    public record PosBundle(UUID id, String code, String name, boolean barcodeMatch, boolean sellable, List<PosBundlePart> parts) {
    }

    /** {@code similar}: nothing matched as typed, so these only look alike and the person must choose one (POS-02). */
    public record PosItems(List<PosItem> items, List<PosBundle> bundles, boolean similar) {
        PosItems(List<PosItem> items, List<PosBundle> bundles) {
            this(items, bundles, false);
        }
    }

    public record NewLine(UUID itemId, UUID batchId, String qty, String looseQty, String discountPct,
            String fefoReason, UUID convertedFromItemId) {
        public NewLine(UUID itemId, UUID batchId, String qty, String looseQty, String discountPct, String fefoReason) {
            this(itemId, batchId, qty, looseQty, discountPct, fefoReason, null);
        }
    }

    public record NewService(UUID serviceId, String qty) {
    }

    public record NewPayment(String tender, String amount, String reference, UUID terminalId) {

        public NewPayment(String tender, String amount, String reference) {
            this(tender, amount, reference, null);
        }
    }

    /** POS-30: optional details of a walk-in, stored on the bill. A mobile needs the person's consent. */
    public record WalkIn(String mobile, Integer age, String gender, String address, boolean consent) {
    }

    public record NewBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId,
            String billDiscountPct, List<NewLine> lines, List<NewPayment> payments, WalkIn walkIn, UUID doctorId,
            List<NewService> services, List<String> safetyConfirmed, String couponCode, boolean withOffers, UUID pharmacistId) {

        /** Without offers: a quotation keeps the price it promised. */
        public NewBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId, String billDiscountPct, List<NewLine> lines,
                List<NewPayment> payments, WalkIn walkIn, UUID doctorId, List<NewService> services, List<String> safetyConfirmed) {
            this(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, walkIn, doctorId, services, safetyConfirmed, null, false, null);
        }

        public NewBill {
            lines = lines == null ? List.of() : lines;
            services = services == null ? List.of() : services;
            safetyConfirmed = safetyConfirmed == null ? List.of() : safetyConfirmed;
        }

        public NewBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId,
            String billDiscountPct, List<NewLine> lines, List<NewPayment> payments) {
            this(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, null, null, null, null);
        }

        /** A bill priced offline got no offers at the counter, so it gets none when it is posted (DSK-02). */
        public NewBill withoutOffers() {
            return new NewBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, walkIn,
                    doctorId, services, safetyConfirmed, null, false, pharmacistId);
        }

        NewBill withLines(List<NewLine> next) {
            return new NewBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, next, payments, walkIn,
                    doctorId, services, safetyConfirmed, couponCode, withOffers, pharmacistId);
        }

        NewBill withSafetyConfirmed(List<String> keys) {
            return new NewBill(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, walkIn,
                    doctorId, services, keys, couponCode, withOffers, pharmacistId);
        }
    }

    public record PosLineView(UUID itemId, UUID batchId, String itemName, String packLabel, String manufacturerName,
            String hsnCode, String schedule, String batchNo, LocalDate expiryDate, String qty, String looseQty,
            String mrp, String rate, String discountPct, String discount, String billDiscount, String taxable,
            String gstRate, String gst, String cess, String total, String offerDiscount) {
    }

    public record PosTotals(String subTotal, String itemDiscount, String billDiscount, String taxable, String cgst,
            String sgst, String igst, String cess, String roundOff, String grandTotal, String services, String offerDiscount) {
    }

    /** An offer on the bill (PRC-15); {@code couponCode} when a code brought it. */
    public record PosOffer(UUID offerId, String name, String couponCode, String discount) {
    }

    /** A service on the bill as priced (POS-26). */
    public record PosServiceView(UUID serviceId, String name, String sacCode, String qty, String rate, String taxable,
            String gstRate, String gst, String total) {
    }

    /**
     * {@code interState}: IGST is charged, because the place of supply is another state than the shop's (GST-01).
     * {@code couponProblem}: why the typed code takes nothing off; the bill can't be saved with such a code.
     */
    public record PosQuote(List<PosLineView> lines, PosTotals totals, List<PosServiceView> services, boolean interState, List<PosOffer> offers,
            String couponProblem, List<UUID> onlineOnlyItemIds) {
    }

    public record PosBill(UUID id, String docNo, LocalDate docDate, String grandTotal, String tendered,
            String changeDue, String paymentLabel, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PosOptions options() {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        List<PosOption> usable = usableBranches(tenantId).stream()
                .map(b -> new PosOption(b.id().toString(), b.name())).toList();
        List<PosOption> tenders = lookups.options("pos_tender").stream()
                .map(o -> new PosOption(o.code(), o.label())).toList();
        List<PosBillStore.Pharmacist> pharmacists = store.pharmacists(tenantId);
        UUID me = TenantContext.userId().orElse(null);
        return new PosOptions(usable, tenders, settings.flag("pricing.loose_sale"), permissions.has(FEFO_OVERRIDE),
                String.valueOf(settings.number("pricing.max_discount_percent")), settings.text("invoice.upi_id"),
                lookups.options("gender").stream().map(o -> new PosOption(o.code(), o.label())).toList(),
                permissions.has(CONVERT), permissions.has(ServiceItemService.MANAGE),
                settings.option("compliance.safety_warnings"), mayConfirmSafety(),
                tenants.displayName(tenantId).orElse(null), facts.healthConsentText().orElse(null), printer,
                pharmacists.stream().map(p -> new PosPharmacist(p.id(), p.name(), p.regNo(), p.branchId())).toList(),
                pharmacists.stream().filter(p -> me != null && me.equals(p.userId())).map(PosBillStore.Pharmacist::id).findFirst().orElse(null),
                terminals.findInOrder(tenantId).stream().filter(CardTerminal::isActive)
                        .map(c -> new PosCardTerminal(c.getId(), c.getName(), c.getBranchId())).toList());
    }

    /** Settings under which anyone who bills may go on. */
    private static final Set<String> NO_PHARMACIST = Set.of(SAFETY_OFF, "BILLER");

    /** Whose word is enough for a safety warning is the business's choice (CMP-13). */
    private boolean mayConfirmSafety() {
        return NO_PHARMACIST.contains(settings.option("compliance.safety_warnings")) || permissions.has(CONFIRM_SAFETY);
    }

    @Transactional(readOnly = true)
    public PosItems search(UUID branchId, String q) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        String text = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (text.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_POS_SEARCH_TOO_SHORT",
                    "Type at least 2 letters to search.").setProperty("field", "q");
        }
        UUID branch = branch(tenantId, branchId);
        List<Item> found = items.search(tenantId, text, FOUND_MAX);
        List<BillingItems.Bundle> kits = items.searchBundles(tenantId, text, 5);
        boolean similar = found.isEmpty() && kits.isEmpty() && text.length() >= SIMILAR_MIN && !text.matches("[0-9 ]+");
        if (similar) {
            found = items.searchSimilar(tenantId, text, FOUND_MAX);
        }
        Map<UUID, Item> parts = items.find(tenantId, kits.stream().flatMap(k -> k.parts().stream()).map(BillingItems.BundlePart::itemId).distinct().toList())
                .stream().collect(Collectors.toMap(Item::id, i -> i));
        List<UUID> stockOf = java.util.stream.Stream.concat(found.stream().map(Item::id), parts.keySet().stream()).distinct().toList();
        Map<UUID, List<Batch>> batches = stock.sellable(tenantId, branch, stockOf, lastBlockedDate()).stream().collect(Collectors.groupingBy(Batch::itemId));
        List<ProhibitedStock.Entry> listed = listed(tenantId, stockOf, batches);
        LocalDate today = today();
        SellerTax seller = sellerTax.ofBranch(tenantId, branch);
        Map<UUID, String> racks = items.racks(tenantId, branch, stockOf);
        List<PosBundle> bundles = kits.stream().map(k -> {
            List<PosBundlePart> ps = k.parts().stream().filter(p -> parts.containsKey(p.itemId()))
                    .map(p -> new PosBundlePart(plain(p.qty()), explained(posItem(parts.get(p.itemId()), batches, today, seller), listed).on(racks.get(p.itemId())))).toList();
            // Sellable when every component has a batch holding at least one kit's worth.
            boolean sellable = ps.size() == k.parts().size() && k.parts().stream().allMatch(p -> batches.getOrDefault(p.itemId(), List.of()).stream()
                    .anyMatch(b -> b.onHandQty().compareTo(p.qty()) >= 0));
            return new PosBundle(k.id(), k.code(), k.name(), k.barcodeMatch(), sellable, ps);
        }).toList();
        return new PosItems(found.stream().map(i -> explained(posItem(i, batches, today, seller), listed).on(racks.get(i.id()))).toList(), bundles, similar && !found.isEmpty());
    }

    // ------------------------------------------------------------------ counter lookups

    public record PosLastLine(UUID itemId, String itemName, String qty, String looseQty, String discountPct, PosItem item) {
    }

    public record PosLastBill(String docNo, LocalDate docDate, List<PosLastLine> lines) {
    }

    public record PosLastRate(UUID itemId, String rate, String discountPct, String docNo, LocalDate docDate) {
    }

    public record PosLastRates(List<PosLastRate> items) {
    }

    /** POS-16, POS-24: the same salts, strength and form, in stock first, then by the business's expiry and margin weights. */
    @Transactional(readOnly = true)
    public PosItems substitutes(UUID branchId, UUID itemId) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        if (items.find(tenantId, List.of(itemId)).isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                    "This medicine doesn't exist or is not active.");
        }
        return new PosItems(substitutesOf(tenantId, branch(tenantId, branchId), itemId).stream().map(Substitute::shown).toList(), List.of());
    }

    /** {@code first} null: no stock. */
    private record Substitute(Item item, Batch first, BigDecimal margin, PosItem shown) {
    }

    private List<Substitute> substitutesOf(UUID tenantId, UUID branchId, UUID itemId) {
        List<Item> same = items.substitutes(tenantId, itemId, FOUND_MAX);
        if (same.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Batch>> batches = stock.sellable(tenantId, branchId, same.stream().map(Item::id).toList(), lastBlockedDate())
                .stream().collect(Collectors.groupingBy(Batch::itemId));
        LocalDate today = today();
        SellerTax seller = sellerTax.ofBranch(tenantId, branchId);
        boolean seesMargin = permissions.has(MARGIN);
        List<CounterChoices.Candidate<Substitute>> all = same.stream().map(i -> {
            // A price above the printed MRP can't be billed (PRC-08), so that batch is not a recommendation.
            Batch first = batches.getOrDefault(i.id(), List.of()).stream().filter(b -> packRate(b).compareTo(b.mrp()) <= 0).findFirst().orElse(null);
            BigDecimal margin = first == null ? null : margin(i, first, today, seller);
            return new CounterChoices.Candidate<>(new Substitute(i, first, margin, posItem(i, batches, today, seller, seesMargin ? margin : null)),
                    first == null ? null : first.expiryDate(), margin);
        }).toList();
        return CounterChoices.rank(all, settings.number("pricing.recommend_expiry_weight"), settings.number("pricing.recommend_margin_weight"));
    }

    /** Percent of the price before GST; null when the cost or the tax rate isn't recorded. */
    private BigDecimal margin(Item item, Batch batch, LocalDate today, SellerTax seller) {
        TaxRateDirectory.Rate tax = item.hsnCode() == null ? null : taxRates.forHsn(item.hsnCode(), today).orElse(null);
        if (batch.unitCost() == null || batch.unitCost().signum() <= 0 || tax == null || packRate(batch).signum() <= 0) {
            return null;
        }
        BigDecimal rate = packRate(batch);
        if (settings.flag("pricing.mrp_inclusive")) {
            BigDecimal cess = tax.cess() == null ? BigDecimal.ZERO : seller.rate(tax.cess());
            rate = rate.multiply(HUNDRED).divide(HUNDRED.add(seller.rate(tax.rate())).add(cess), 4, RoundingMode.HALF_UP);
        }
        return Margin.compute(rate, batch.unitCost()).marginPct();
    }

    // ------------------------------------------------------------------ lower-price equivalents (POS-23)

    public record ConvertLine(UUID itemId, UUID batchId, String qty, String looseQty) {
    }

    /** Give {@code qty} packs or {@code looseQty} units of {@code item} from its first batch instead of line {@code line} (from 0). */
    public record PosConversion(int line, UUID fromItemId, String fromName, PosItem item, UUID batchId, String qty, String looseQty,
            String saving, String marginPct) {
    }

    /** {@code prescriptionOnly}: medicines left alone because they need a prescription. */
    public record PosConversions(List<PosConversion> items, String totalSaving, List<String> prescriptionOnly) {
    }

    @Transactional(readOnly = true)
    public PosConversions conversions(UUID wantedBranch, List<ConvertLine> lines) {
        permissions.require(CREATE);
        permissions.require(CONVERT);
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = branch(tenantId, wantedBranch);
        List<UUID> ids = lines.stream().map(ConvertLine::itemId).distinct().toList();
        Map<UUID, Item> found = items.find(tenantId, ids).stream().collect(Collectors.toMap(Item::id, Function.identity()));
        Map<UUID, Batch> batches = stock.sellable(tenantId, branchId, ids, lastBlockedDate()).stream()
                .collect(Collectors.toMap(Batch::id, Function.identity()));
        Set<UUID> keep = settings.flag("pricing.convert_prescription_items") ? Set.of() : facts.needPrescription(found.keySet());
        boolean loose = settings.flag("pricing.loose_sale");
        boolean seesMargin = permissions.has(MARGIN);
        Map<UUID, BigDecimal> left = new HashMap<>();
        List<PosConversion> out = new ArrayList<>();
        BigDecimal saved = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            ConvertLine l = lines.get(i);
            Item from = found.get(l.itemId());
            Batch batch = batches.get(l.batchId());
            if (from == null || batch == null || !batch.itemId().equals(l.itemId()) || keep.contains(l.itemId())) {
                continue;
            }
            BigDecimal looseQty = blankToNull(l.looseQty()) == null ? null : quantity(l.looseQty(), "lines[" + i + "].looseQty");
            BigDecimal qty = looseQty != null ? null : quantity(l.qty(), "lines[" + i + "].qty");
            CounterChoices.Pack was = new CounterChoices.Pack(packRate(batch), from.unitsPerPack(), batch.onHandQty());
            Substitute best = null;
            CounterChoices.Switch swap = null;
            for (Substitute s : substitutesOf(tenantId, branchId, l.itemId())) {
                // The bill takes the first-expiry batch, so only that one is offered.
                if (s.first() == null || s.item().discontinued() || !s.first().id().equals(s.shown().batches().getFirst().id())) {
                    continue;
                }
                CounterChoices.Switch c = CounterChoices.convert(was, qty, looseQty, new CounterChoices.Pack(packRate(s.first()),
                        s.item().unitsPerPack(), left.getOrDefault(s.first().id(), s.first().onHandQty())), loose).orElse(null);
                if (c != null && (swap == null || c.saving().compareTo(swap.saving()) > 0)) {
                    best = s;
                    swap = c;
                }
            }
            if (best == null) {
                continue;
            }
            BigDecimal packs = swap.qty() != null ? swap.qty() : swap.looseQty().divide(best.item().unitsPerPack(), 4, RoundingMode.HALF_UP);
            left.put(best.first().id(), left.getOrDefault(best.first().id(), best.first().onHandQty()).subtract(packs));
            saved = saved.add(swap.saving());
            out.add(new PosConversion(i, from.id(), from.name(), best.shown(), best.first().id(), plain(swap.qty()), plain(swap.looseQty()),
                    amount(swap.saving()), seesMargin ? plain(best.margin()) : null));
        }
        return new PosConversions(out, amount(saved), found.values().stream().filter(x -> keep.contains(x.id())).map(Item::name).sorted().toList());
    }

    /** POS-17: the customer's last bill with today's stock of each line, so it can be billed again. */
    @Transactional(readOnly = true)
    public PosLastBill lastBill(UUID branchId, UUID partyId) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, partyId);
        List<PosBillStore.Sold> lines = store.lastBill(tenantId, partyId);
        if (lines.isEmpty()) {
            return new PosLastBill(null, null, List.of());
        }
        Map<UUID, PosItem> now = priced(tenantId, branch(tenantId, branchId),
                items.find(tenantId, lines.stream().map(PosBillStore.Sold::itemId).distinct().toList()))
                .stream().collect(Collectors.toMap(PosItem::id, Function.identity()));
        return new PosLastBill(lines.get(0).docNo(), lines.get(0).docDate(), lines.stream()
                .map(l -> new PosLastLine(l.itemId(), l.itemName(), plain(l.qty()), plain(l.looseQty()), plain(l.discountPct()), now.get(l.itemId())))
                .toList());
    }

    /** MKT-05: what this customer last paid for each of the medicines on the bill. */
    @Transactional(readOnly = true)
    public PosLastRates lastRates(UUID partyId, List<UUID> itemIds) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, partyId);
        if (itemIds.isEmpty() || itemIds.size() > MAX_LINES) {
            throw bad("SALES_POS_TOO_MANY_LINES", "itemId", "Ask about 1 to " + MAX_LINES + " medicines.");
        }
        return new PosLastRates(store.lastRates(tenantId, partyId, itemIds).stream()
                .map(l -> new PosLastRate(l.itemId(), amount(l.rate()), plain(l.discountPct()), l.docNo(), l.docDate())).toList());
    }

    private List<PosItem> priced(UUID tenantId, UUID branchId, List<Item> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<Batch>> batches = stock.sellable(tenantId, branchId, found.stream().map(Item::id).toList(), lastBlockedDate())
                .stream().collect(Collectors.groupingBy(Batch::itemId));
        LocalDate today = today();
        SellerTax seller = sellerTax.ofBranch(tenantId, branchId);
        List<ProhibitedStock.Entry> listed = listed(tenantId, found.stream().map(Item::id).toList(), batches);
        return found.stream().map(i -> explained(posItem(i, batches, today, seller), listed)).toList();
    }

    /** The banned and recalled entries of the medicines that have nothing to sell; one query for all of them. */
    private List<ProhibitedStock.Entry> listed(UUID tenantId, java.util.Collection<UUID> itemIds, Map<UUID, List<Batch>> batches) {
        return prohibited.active(tenantId, itemIds.stream().filter(id -> !batches.containsKey(id)).toList());
    }

    private static PosItem explained(PosItem item, List<ProhibitedStock.Entry> listed) {
        return ProhibitedStock.covering(listed, item.id(), null)
                .map(e -> item.blocked(refusal(item.name(), e))).orElse(item);
    }

    private static String refusal(String name, ProhibitedStock.Entry entry) {
        return name + " " + entry.reason() + ", so it can't be sold.";
    }

    private PosItem posItem(Item i, Map<UUID, List<Batch>> batches, LocalDate today, SellerTax seller) {
        return posItem(i, batches, today, seller, null);
    }

    /** MKT-07: the near-expiry discount, held to the person's own limit; null when none applies. */
    private String suggestedDiscount(Item item, Batch batch, LocalDate today) {
        if (!settings.flag("pricing.near_expiry_discount_enabled")
                || batch.expiryDate().isAfter(today.plusDays(settings.number("stock.near_expiry_days")))) {
            return null;
        }
        BigDecimal pct = BigDecimal.valueOf(settings.number("pricing.near_expiry_discount_percent")).min(discounts.maximumPct(item.id(), null));
        return pct.signum() > 0 ? plain(pct) : null;
    }

    private PosItem posItem(Item i, Map<UUID, List<Batch>> batches, LocalDate today, SellerTax seller, BigDecimal margin) {
        return new PosItem(i.id(), i.code(), i.name(), i.genericName(), i.composition(), i.manufacturerName(), i.packLabel(), plain(i.unitsPerPack()),
                i.hsnCode(), i.schedule(),
                i.hsnCode() == null ? null : taxRates.forHsn(i.hsnCode(), today).map(r -> plain(seller.rate(r.rate()))).orElse(null),
                i.discontinued(), i.barcodeMatch(),
                batches.getOrDefault(i.id(), List.of()).stream().map(b -> new PosBatch(b.id(), b.batchNo(), b.expiryDate(), amount(b.mrp()), amount(packRate(b)),
                        plain(b.onHandQty()), suggestedDiscount(i, b, today))).toList(), plain(margin), null, null);
    }

    /**
     * Gives every line that names no batch the earliest-expiry sellable batch of its medicine, as the counter's FEFO default would
     * (POS-19: a quotation is made and converted without choosing batches). A medicine with nothing sellable keeps no batch and is
     * refused by the pricing with the counter's own message. One batch must cover the line; splitting across batches is not done.
     */
    @Transactional(readOnly = true)
    public NewBill withEarliestBatches(NewBill bill) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = branch(tenantId, bill.branchId());
        List<UUID> itemIds = bill.lines().stream().map(NewLine::itemId).distinct().toList();
        Map<UUID, List<Batch>> byItem = stock.sellable(tenantId, branchId, itemIds, lastBlockedDate()).stream().collect(Collectors.groupingBy(Batch::itemId));
        List<NewLine> lines = bill.lines().stream().map(l -> {
            if (l.batchId() != null) {
                return l;
            }
            List<Batch> batches = byItem.getOrDefault(l.itemId(), List.of());
            return batches.isEmpty() ? l : new NewLine(l.itemId(), batches.get(0).id(), l.qty(), l.looseQty(), l.discountPct(), l.fefoReason(), l.convertedFromItemId());
        }).toList();
        return bill.withLines(lines);
    }

    @Transactional(readOnly = true)
    public PosQuote quote(NewBill bill, UUID approvalKey) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        Priced priced = price(tenantId, branch(tenantId, bill.branchId()), bill, approvalKey, now(), true);
        return new PosQuote(priced.lines().stream().map(PosBillService::view).toList(), view(priced.totals(), priced.servicesTotal()),
                priced.services().stream().map(PosBillService::view).toList(), priced.interState(),
                priced.offers().applied().stream().map(o -> new PosOffer(o.offerId(), o.name(), o.couponCode(), amount(o.discount()))).toList(),
                priced.offers().couponProblem(), onlineOnly(priced.lines()));
    }

    /**
     * MOB-06: the medicines of this bill that need a prescription or a schedule register. A counter without an offline copy
     * must not keep such a bill to send later (the rule of offline billing, ADR-0029).
     */
    private List<UUID> onlineOnly(List<PricedLine> lines) {
        List<UUID> ids = lines.stream().map(l -> l.item().id()).distinct().toList();
        if (ids.isEmpty()) {
            return ids;
        }
        Set<UUID> prescription = facts.needPrescription(ids);
        Set<UUID> register = facts.needPatientName(ids);
        return ids.stream().filter(i -> prescription.contains(i) || register.contains(i)).toList();
    }

    // ------------------------------------------------------------------ post

    @Transactional
    public PosBill post(NewBill bill, UUID idempotencyKey) {
        return post(bill, idempotencyKey, now(), true, null, null);
    }

    /** The number a computer already printed on a bill, from its own series. */
    public record OfflineNumber(UUID deviceId, String docNo) {
    }

    /**
     * A bill issued offline earlier is dated that day: its number, financial year and offers follow that moment. Its number
     * is {@code printed}, or the branch's next when null. With a {@code counterTotal} it is refused with {@code SALES_POS_OFFLINE_TOTAL_MISMATCH} when the server
     * does not come to the total the counter took from the customer.
     */
    @Transactional
    public PosBill post(NewBill bill, UUID idempotencyKey, Instant issuedAt, BigDecimal counterTotal, OfflineNumber printed) {
        return post(bill, idempotencyKey, LocalDateTime.ofInstant(issuedAt, INDIA), false, counterTotal, printed);
    }

    /**
     * {@code atCounter} false: the medicines were already handed over offline, so nobody can confirm a safety warning or
     * ask the patient's name any more. What was missed goes in the audit entry instead of blocking the bill.
     */
    private PosBill post(NewBill bill, UUID idempotencyKey, LocalDateTime issuedAt, boolean atCounter, BigDecimal counterTotal,
            OfflineNumber printed) {
        LocalDate docDate = issuedAt.toLocalDate();
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Sign in again to continue."));
        UUID branchId = branch(tenantId, bill.branchId());
        PosBillStore.Posted earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
        if (earlier != null) {
            if (!earlier.branchId().equals(branchId)) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                        "This request was already used for a different bill.");
            }
            return posted(earlier);
        }
        UUID companyId = store.companyOf(tenantId, branchId).orElseThrow();
        CustomerRef customer = customer(tenantId, bill.partyId());
        String customerName = customer != null ? customer.name()
                : HeldBillRules.text(bill.customerName(), HeldBillRules.CUSTOMER_NAME_MAX,
                        "SALES_POS_CUSTOMER_NAME_INVALID", "customerName", "customer name");
        WalkIn walkIn = walkIn(bill.walkIn(), customer);
        Priced priced = price(tenantId, branchId, bill, idempotencyKey, issuedAt, atCounter);
        if (atCounter && priced.offers().couponProblem() != null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_COUPON_NOT_USED", priced.offers().couponProblem()).setProperty("field", "couponCode");
        }
        PosMaths.Totals t = priced.totals();
        if (counterTotal != null && counterTotal.compareTo(t.grandTotal()) != 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_OFFLINE_TOTAL_MISMATCH",
                    "The counter billed ₹" + amount(counterTotal) + " offline but the server comes to ₹" + amount(t.grandTotal())
                            + ". Check the prices and GST rates before posting it.");
        }
        List<UUID> billed = priced.lines().stream().map(l -> l.item().id()).distinct().toList();
        prescriptions.enforce(branchId, billed, bill.prescriptionId());
        List<String> missed = new ArrayList<>();
        if (customerName == null && bill.prescriptionId() == null) {
            patientName(billed, priced.lines(), atCounter, missed);
        }
        List<Warning> warnings = confirmedWarnings(tenantId, bill, billed, atCounter, missed);
        DoctorRef doctor = doctor(tenantId, bill);
        PosBillStore.Pharmacist pharmacist = pharmacist(tenantId, branchId, bill.pharmacistId(), atCounter);
        Money money = money(tenantId, branchId, bill.payments(), t.grandTotal(), customer);
        UUID id = Uuids.v7();
        if (money.credit().signum() > 0) {
            CreditGate.Decision d = credit.enforce(tenantId, customer.id(), dues.of(tenantId, customer.id()).outstanding(),
                    BigDecimal.ZERO, money.credit(), id);
            if (!d.allowed() && !atCounter) {
                // The goods left the shop: the debt is real, so it is recorded and the people who manage credit are told.
                missed.add("Past the credit rules of " + customer.name());
                overCredit(tenantId, customer.name(), d.refusal(customer.name()));
            } else if (!d.allowed()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CREDIT_LIMIT_EXCEEDED",
                        d.refusal(customer.name()))
                        .setProperty("field", "payments");
            }
        }
        BranchFiscalYear.YearRef year = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.CONFLICT, "SALES_POS_NO_FINANCIAL_YEAR",
                "There is no financial year for today. Ask the owner to add it."));
        // Allocated last: a refused bill rolls the whole transaction back, so the series has no gap.
        if (printed != null && store.docNoUsed(tenantId, branchId, year.id(), printed.docNo())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_POS_OFFLINE_NUMBER_USED",
                    "Bill number " + printed.docNo() + " is already on another bill.");
        }
        String docNo = (printed == null ? numbers.next(branchId, SERIES, year.id(), null)
                : numbers.issued(branchId, SERIES, year.id(), printed.deviceId(), printed.docNo())).number();

        List<PosBillStore.Line> lines = new ArrayList<>();
        List<SaleStock.Take> takes = new ArrayList<>();
        int no = 1;
        for (PricedLine l : priced.lines()) {
            UUID lineId = Uuids.v7();
            PosMaths.Priced p = l.priced();
            lines.add(new PosBillStore.Line(lineId, no++, l.item().id(), l.item().name(), l.batch().id(),
                    l.batch().batchNo(), l.batch().expiryDate(), p.stockPacks(), l.looseQty(), l.batch().mrp(),
                    p.unitRate(), l.discountPct(), p.itemDiscount().add(p.offerDiscount()).add(p.billDiscount()), p.billDiscount(),
                    l.gstRate(), l.cessRate(), p.taxable(), p.cgst(), p.sgst(), p.igst(), p.cess(), p.total(),
                    l.item().hsnCode(), l.item().manufacturerName(), l.item().packLabel(), l.item().schedule(),
                    l.fefoReason(), l.convertedFrom() == null ? null : l.convertedFrom().id(),
                    l.convertedFrom() == null ? null : l.convertedFrom().name(), p.offerDiscount()));
            takes.add(new SaleStock.Take(lineId, l.batch().id(), p.stockPacks(), l.fefoReason()));
        }
        try {
            store.insert(tenantId, new PosBillStore.Header(id, branchId, companyId, year.id(), docNo, docDate,
                    customer == null ? null : customer.id(), customerName, money.label(), bill.prescriptionId(),
                    t.gross(), t.itemDiscount().add(t.offerDiscount()).add(t.billDiscount()), t.billDiscount(), t.taxable(), t.cgst(),
                    t.sgst(), t.igst(), t.cess(), t.roundOff(), t.grandTotal(), money.tendered(), money.change(),
                    idempotencyKey, walkIn.mobile(), walkIn.age(), walkIn.gender(), walkIn.address(),
                    priced.customerGstin(), priced.placeOfSupply(), doctor == null ? null : doctor.id(), doctor == null ? null : doctor.name(),
                    priced.servicesTotal(), t.offerDiscount(), !priced.seller().chargesTax(), priced.seller().composition(), pharmacist), lines, money.payments(), userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_IDEMPOTENCY_IN_PROGRESS",
                    "This bill is already being saved. Try again in a moment.");
        }
        store.insertServices(tenantId, branchId, id, priced.services(), userId, clock.instant());
        store.insertSafetyAcks(tenantId, branchId, id, warnings.stream().map(w -> new PosBillStore.SafetyAck(w.kind().name(),
                cut(String.join(", ", w.medicines()), 500))).toList(), userId, clock.instant());
        if (!takes.isEmpty()) {
            stock.sell(tenantId, branchId, id, takes, userId);
        }
        for (VoucherPart v : money.vouchers()) {
            giftVouchers.redeem(tenantId, branchId, v.code(), v.amount(), id, docDate, v.field());
        }
        offers.record(priced.ask(), id, docDate, t.grandTotal(), priced.offers().applied());
        events.publishEvent(new SalePosted(tenantId, id));
        if (bill.prescriptionId() != null) {
            prescriptions.attach(bill.prescriptionId(), id, docNo);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_INVOICE, id, "Billed " + docNo)
                .after(snapshot(docNo, t, lines, money, priced.services(), warnings, missed, priced.offers().applied())));
        return new PosBill(id, docNo, docDate, amount(t.grandTotal()), amount(money.tendered()), amount(money.change()),
                money.label(), false);
    }

    private void overCredit(UUID tenantId, String customer, String why) {
        String title = "Offline credit sale past the limit";
        recipients.holdersOf(tenantId, "credit.override.grant").forEach(user -> notifier.notify(user,
                new InAppNotifier.Notice("OFFLINE_CREDIT", InAppNotifier.Severity.WARNING, title, cut(customer + ": " + why, 500), "/wholesale/credit")));
    }

    /**
     * Who dispensed the bill: the pharmacist chosen at the counter, else the one the signed-in login belongs to, else nobody.
     * A bill already made offline is never refused for a pharmacist who left since; it is saved without one.
     */
    private PosBillStore.Pharmacist pharmacist(UUID tenantId, UUID branchId, UUID chosen, boolean atCounter) {
        UUID me = TenantContext.userId().orElse(null);
        Optional<PosBillStore.Pharmacist> found = store.pharmacists(tenantId).stream()
                .filter(p -> p.branchId() == null || p.branchId().equals(branchId))
                .filter(p -> chosen != null ? chosen.equals(p.id()) : me != null && me.equals(p.userId())).findFirst();
        if (chosen != null && found.isEmpty() && atCounter) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_PHARMACIST_INVALID",
                    "Choose an active pharmacist who works at this branch.").setProperty("field", "pharmacistId");
        }
        return found.orElse(null);
    }

    // ------------------------------------------------------------------ pricing

    private record PricedLine(Item item, Batch batch, BigDecimal looseQty, BigDecimal discountPct, BigDecimal gstRate,
            BigDecimal cessRate, String fefoReason, Item convertedFrom, PosMaths.Line asked, PosMaths.Priced priced) {

        PricedLine withOffer(BigDecimal amount, PriceMode mode, boolean intraState) {
            return amount.signum() == 0 ? this : new PricedLine(item, batch, looseQty, discountPct, gstRate, cessRate, fefoReason, convertedFrom, asked,
                    PosMaths.price(asked.withOffer(amount), mode, intraState));
        }
    }

    private record Priced(List<PricedLine> lines, List<PosBillStore.ServiceLine> services, BigDecimal servicesTotal,
            PosMaths.Totals totals, String customerGstin, String placeOfSupply, boolean interState, Offers.Ask ask, Offers.Outcome offers,
            SellerTax seller) {
    }

    // ------------------------------------------------------------------ people and safety (POS-05, POS-30, CMP-13)

    /** The doctor on a bill without a prescription; with one, the prescription's own doctor counts. */
    private DoctorRef doctor(UUID tenantId, NewBill bill) {
        if (bill.doctorId() == null || bill.prescriptionId() != null) {
            return null;
        }
        return facts.doctor(tenantId, bill.doctorId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_POS_DOCTOR_NOT_FOUND", "This doctor doesn't exist.").setProperty("field", "doctorId"));
    }

    private void patientName(List<UUID> billed, List<PricedLine> lines, boolean atCounter, List<String> missed) {
        Set<UUID> needed = facts.needPatientName(billed);
        if (needed.isEmpty()) {
            return;
        }
        String names = lines.stream().map(PricedLine::item).filter(i -> needed.contains(i.id())).map(Item::name).distinct()
                .collect(Collectors.joining(", "));
        if (atCounter) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_PATIENT_NAME_REQUIRED",
                    "Enter the patient's name: " + names + " goes in the schedule register.").setProperty("field", "customerName");
        }
        missed.add("No patient name for " + names);
    }

    /** Every warning found on the bill, all of them confirmed; a warning nobody confirmed refuses the bill. */
    private List<Warning> confirmedWarnings(UUID tenantId, NewBill bill, List<UUID> billed, boolean atCounter, List<String> missed) {
        if (billed.isEmpty() || SAFETY_OFF.equals(settings.option("compliance.safety_warnings"))) {
            return List.of();
        }
        List<Warning> found = facts.safety(tenantId, bill.partyId(), billed, true).warnings();
        List<Warning> open = found.stream().filter(w -> !bill.safetyConfirmed().contains(w.key())).toList();
        if (!atCounter) {
            open.forEach(w -> missed.add("Not confirmed: " + w.message()));
            return found.stream().filter(w -> !open.contains(w)).toList();
        }
        if (!found.isEmpty() && !mayConfirmSafety()) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "SALES_POS_SAFETY_PHARMACIST_NEEDED",
                    "A pharmacist must confirm a safety warning on this bill. Hold the bill for them.");
        }
        if (!open.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_SAFETY_UNCONFIRMED",
                    "Confirm the safety warning first: " + open.getFirst().message())
                    .setProperty("warnings", open.stream().map(Warning::key).toList());
        }
        return found;
    }

    private Priced price(UUID tenantId, UUID branchId, NewBill bill, UUID approvalKey, LocalDateTime moment, boolean checkLimits) {
        if (bill.lines().isEmpty() && bill.services().isEmpty()) {
            throw bad("SALES_POS_LINES_REQUIRED", "lines", "Add at least one medicine or service to the bill.");
        }
        if (bill.lines().size() + bill.services().size() > MAX_LINES) {
            throw bad("SALES_POS_TOO_MANY_LINES", "lines", "A bill can have at most " + MAX_LINES + " lines.");
        }
        BigDecimal billPct = percent(bill.billDiscountPct(), "billDiscountPct");
        List<UUID> itemIds = bill.lines().stream().map(NewLine::itemId).distinct().toList();
        Map<UUID, Item> found = items.find(tenantId, itemIds).stream()
                .collect(Collectors.toMap(Item::id, Function.identity()));
        Map<UUID, List<Batch>> byItem = stock.sellable(tenantId, branchId, itemIds, lastBlockedDate()).stream()
                .collect(Collectors.groupingBy(Batch::itemId));
        PriceMode mode = settings.flag("pricing.mrp_inclusive") ? PriceMode.MRP_INCLUSIVE : PriceMode.EXCLUSIVE;
        boolean looseAllowed = settings.flag("pricing.loose_sale");
        LocalDate today = today();
        // GST-01: over the counter the supply is where the shop is, unless the business bills by the customer's state.
        String shopState = store.stateOf(tenantId, branchId).orElse(null);
        CustomerLookup.TaxPlace buyer = bill.partyId() == null ? null : customers.taxPlace(tenantId, bill.partyId()).orElse(null);
        String place = buyer != null && buyer.stateCode() != null && "CUSTOMER_STATE".equals(settings.option("billing.counter_place_of_supply"))
                ? buyer.stateCode() : shopState;
        boolean intraState = place == null || shopState == null || place.equals(shopState);
        // A composition dealer or an unregistered firm may not collect GST: the MRP is then all price, on a bill of supply.
        SellerTax seller = sellerTax.ofBranch(tenantId, branchId);
        if (seller.composition() && !intraState) {
            throw compositionInterState();
        }
        Map<UUID, BigDecimal> taken = new HashMap<>();
        Map<UUID, BigDecimal> soldOfItem = new HashMap<>();
        boolean reservedBlocksSale = settings.flag("stock.reserved_blocks_sale");
        List<PricedLine> out = new ArrayList<>();
        for (int i = 0; i < bill.lines().size(); i++) {
            NewLine l = bill.lines().get(i);
            String at = "lines[" + i + "].";
            Item item = found.get(l.itemId());
            if (item == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                        "This medicine doesn't exist or is not active.").setProperty("field", at + "itemId");
            }
            List<Batch> batches = byItem.getOrDefault(l.itemId(), List.of());
            Batch batch = batches.stream().filter(b -> b.id().equals(l.batchId())).findFirst()
                    .orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "SALES_POS_BATCH_NOT_SELLABLE",
                            ProhibitedStock.covering(prohibited.active(tenantId, List.of(item.id())), item.id(), null)
                                    .map(e -> refusal(item.name(), e))
                                    .orElse("This batch of " + item.name() + " can't be sold here (no stock, expired, blocked or recalled)."))
                            .setProperty("field", at + "batchId"));
            BigDecimal loose = null;
            BigDecimal qty = null;
            if (l.looseQty() != null && !l.looseQty().isBlank()) {
                if (!looseAllowed || item.unitsPerPack() == null
                        || item.unitsPerPack().compareTo(BigDecimal.ONE) <= 0) {
                    throw bad("SALES_POS_LOOSE_NOT_ALLOWED", at + "looseQty",
                            item.name() + " can't be sold loose.");
                }
                loose = quantity(l.looseQty(), at + "looseQty");
                if (loose.stripTrailingZeros().scale() > 0) {
                    throw bad("SALES_POS_QTY_INVALID", at + "looseQty", "Loose units are whole numbers.");
                }
            } else {
                qty = quantity(l.qty(), at + "qty");
            }
            BigDecimal pct = percent(l.discountPct(), at + "discountPct");
            BigDecimal combined = pct.add(billPct).subtract(pct.multiply(billPct).divide(HUNDRED));
            if (combined.signum() > 0) {
                BigDecimal max = discounts.maximumPct(item.id(), bill.partyId());
                // A manager's approval for this bill (POS-21, keyed by the bill's own client id) lifts the limit up to the percent approved.
                if (combined.compareTo(max) > 0 && !(approvalKey != null && approvals.approved("DISCOUNT", approvalKey, combined))) {
                    throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_DISCOUNT_ABOVE_LIMIT",
                            "The discount on " + item.name() + " is above your limit of " + plain(max) + "%.")
                            .setProperty("field", at + "discountPct");
                }
            }
            TaxRateDirectory.Rate rate = item.hsnCode() == null ? null
                    : taxRates.forHsn(item.hsnCode(), today).orElse(null);
            if (rate == null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_TAX_RATE_MISSING",
                        "There is no GST rate for " + item.name() + ". Set its HSN code and rate first.")
                        .setProperty("field", at + "itemId");
            }
            PosMaths.Line asked = new PosMaths.Line(packRate(batch), batch.mrp(), item.unitsPerPack(), qty, loose, pct, billPct, seller.rate(rate.rate()), seller.rate(rate.cess()));
            PosMaths.Priced p = PosMaths.price(asked, mode, intraState);
            if (p.aboveMrp()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_ABOVE_MRP",
                        item.name() + " would be billed above its MRP.").setProperty("field", at + "batchId");
            }
            if (reservedBlocksSale) {
                // INV-17: only what is not reserved can be sold (on hand of the sellable batches less the claims on the medicine at this branch).
                BigDecimal sold = soldOfItem.merge(item.id(), p.stockPacks(), BigDecimal::add);
                BigDecimal onHand = batches.stream().map(Batch::onHandQty).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal available = onHand.subtract(reservations.reservedQty(tenantId, branchId, item.id()));
                if (sold.subtract(available).compareTo(ROUNDING_SLACK) > 0) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_POS_STOCK_RESERVED", item.name() + ": only " + plain(available.max(BigDecimal.ZERO)) + " is available, the rest is reserved for an order or a held bill.")
                            .setProperty("field", at + "qty");
                }
            }
            BigDecimal soFar = taken.merge(batch.id(), p.stockPacks(), BigDecimal::add);
            if (soFar.subtract(batch.onHandQty()).compareTo(ROUNDING_SLACK) > 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "Batch " + batch.batchNo() + " has only " + plain(batch.onHandQty()) + " left.")
                        .setProperty("field", at + "qty");
            }
            out.add(new PricedLine(item, batch, loose, pct, seller.rate(rate.rate()), seller.rate(rate.cess()),
                    fefo(l.fefoReason(), batch, batches.get(0), item, at), convertedFrom(tenantId, l, at), asked, p));
        }
        Offers.Ask ask = offerAsk(tenantId, branchId, bill, out, moment, checkLimits);
        Offers.Outcome offered = bill.withOffers() ? offers.evaluate(ask) : new Offers.Outcome(List.of(), List.of(), null);
        if (!offered.applied().isEmpty()) {
            for (int i = 0; i < out.size(); i++) {
                out.set(i, out.get(i).withOffer(offered.lineDiscounts().get(i), mode, intraState));
            }
        }
        List<PosMaths.Priced> priced = new ArrayList<>(out.stream().map(PricedLine::priced).toList());
        List<PosBillStore.ServiceLine> services = services(tenantId, bill.services(), mode, intraState, seller, priced);
        BigDecimal servicesTotal = services.stream().map(PosBillStore.ServiceLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Priced(out, services, servicesTotal, PosMaths.totals(priced, settings.flag("pricing.round_grand_total")),
                buyer == null ? null : buyer.gstin(), place, !intraState, ask, offered, seller);
    }

    /** A composition dealer may not supply another state (CGST Act s.10, RESEARCHED_ANSWERS R-14). */
    static MarunthagamException compositionInterState() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_COMPOSITION_INTER_STATE",
                "This company is under the composition scheme, so it can't sell to a customer in another state.")
                .setProperty("field", "partyId");
    }

    /** What the offers look at: every line, with a prescription medicine's worth nothing unless the business lets offers count for them. */
    private Offers.Ask offerAsk(UUID tenantId, UUID branchId, NewBill bill, List<PricedLine> lines, LocalDateTime moment, boolean checkLimits) {
        Set<UUID> left = !bill.withOffers() || lines.isEmpty() || settings.flag("pricing.offers_on_prescription_items") ? Set.of()
                : facts.needPrescription(lines.stream().map(l -> l.item().id()).distinct().toList());
        List<Offers.Line> asked = lines.stream().map(l -> {
            PosMaths.Priced p = l.priced();
            boolean out = left.contains(l.item().id());
            return new Offers.Line(l.item().id(), p.stockPacks(), l.looseQty() == null && !out, out ? BigDecimal.ZERO : p.gross().subtract(p.itemDiscount()),
                    l.batch().expiryDate(), out || l.discountPct().signum() > 0);
        }).toList();
        return new Offers.Ask(tenantId, branchId, bill.partyId(), moment, bill.couponCode(), asked, from -> store.spentSince(tenantId, bill.partyId(), from), checkLimits);
    }

    /** POS-26: the price and GST come from the service, and the bill discount is for medicines only. Adds to {@code priced}. */
    private List<PosBillStore.ServiceLine> services(UUID tenantId, List<NewService> wanted, PriceMode mode, boolean intraState,
            SellerTax seller, List<PosMaths.Priced> priced) {
        Map<UUID, ServiceItem> found = serviceItems.findByTenantIdAndActiveTrueAndIdIn(tenantId, wanted.stream().map(NewService::serviceId).distinct().toList())
                .stream().collect(Collectors.toMap(ServiceItem::getId, Function.identity()));
        List<PosBillStore.ServiceLine> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            ServiceItem row = found.get(wanted.get(i).serviceId());
            if (row == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_SERVICE_NOT_FOUND",
                        "This service doesn't exist or is switched off.").setProperty("field", "services[" + i + "].serviceId");
            }
            BigDecimal qty = quantity(wanted.get(i).qty(), "services[" + i + "].qty");
            PosMaths.Priced p = PosMaths.price(new PosMaths.Line(row.getRate(), row.getRate(), null, qty, null, BigDecimal.ZERO, BigDecimal.ZERO,
                    seller.rate(row.getGstRate()), BigDecimal.ZERO), mode, intraState);
            priced.add(p);
            out.add(new PosBillStore.ServiceLine(row.getId(), row.getName(), row.getSacCode(), qty, row.getRate(), seller.rate(row.getGstRate()), row.isGstExempt(), p.taxable(),
                    p.cgst(), p.sgst(), p.igst(), p.total()));
        }
        return out;
    }

    /** POS-23: the medicine the customer first asked for; it must have the same salts, strength and form. */
    private Item convertedFrom(UUID tenantId, NewLine line, String at) {
        if (line.convertedFromItemId() == null) {
            return null;
        }
        permissions.require(CONVERT);
        Item from = items.find(tenantId, List.of(line.convertedFromItemId())).stream().findFirst().orElse(null);
        // Read from the billed medicine: "same as" works both ways, and only medicines of this business are in the list.
        if (from == null || !items.sameMedicine(tenantId, line.itemId(), from.id())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_CONVERSION_INVALID",
                    "These two medicines don't have the same salts, strength and form.").setProperty("field", at + "convertedFromItemId");
        }
        if (!settings.flag("pricing.convert_prescription_items") && !facts.needPrescription(List.of(from.id(), line.itemId())).isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_CONVERSION_PRESCRIPTION",
                    from.name() + " needs a prescription, so it is sold as prescribed.").setProperty("field", at + "convertedFromItemId");
        }
        return from;
    }

    /** INV-03 / INV-18: passing over the earliest expiry needs the permission and a reason. */
    private String fefo(String reason, Batch chosen, Batch first, Item item, String at) {
        if (!chosen.expiryDate().isAfter(first.expiryDate()) || !settings.flag("stock.fefo_default")) {
            return null;
        }
        String text = HeldBillRules.text(reason, 200, "SALES_POS_FEFO_REASON_INVALID", at + "fefoReason", "reason");
        if (text == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_FEFO_REASON_REQUIRED",
                    "An earlier-expiry batch of " + item.name() + " is in stock. Say why you are passing it over.")
                    .setProperty("field", at + "fefoReason");
        }
        permissions.require(FEFO_OVERRIDE);
        return text;
    }

    // ------------------------------------------------------------------ payments (POS-07)

    private record VoucherPart(String code, BigDecimal amount, String field) {
    }

    private record Money(List<PosBillStore.Payment> payments, List<VoucherPart> vouchers, BigDecimal tendered, BigDecimal change,
            BigDecimal credit, String label) {
    }

    /** A machine since switched off is still taken: the money went through it, perhaps on a bill kept while offline. */
    private UUID terminal(UUID tenantId, UUID branchId, NewPayment p, String at) {
        if (p.terminalId() == null) {
            return null;
        }
        if (!"CARD".equals(p.tender()) || !terminals.existsByTenantIdAndIdAndBranchId(tenantId, p.terminalId(), branchId)) {
            throw bad("SALES_POS_TERMINAL_INVALID", at + "terminalId", "Choose a card machine of this branch.");
        }
        return p.terminalId();
    }

    private Money money(UUID tenantId, UUID branchId, List<NewPayment> wanted, BigDecimal total, CustomerRef customer) {
        List<NewPayment> list = wanted == null ? List.of() : wanted;
        Map<String, String> labels = lookups.options("pos_tender").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal other = BigDecimal.ZERO;
        BigDecimal onCredit = BigDecimal.ZERO;
        List<PosBillStore.Payment> out = new ArrayList<>();
        List<VoucherPart> vouchers = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            NewPayment p = list.get(i);
            String at = "payments[" + i + "].";
            if (!labels.containsKey(p.tender())) {
                throw bad("SALES_POS_TENDER_UNKNOWN", at + "tender", "Choose a payment mode from the list.");
            }
            BigDecimal value = decimal(p.amount(), 2, at + "amount", "SALES_POS_PAYMENT_INVALID",
                    "Enter an amount with up to 2 decimals.");
            if (value.signum() <= 0) {
                throw bad("SALES_POS_PAYMENT_INVALID", at + "amount", "Enter an amount above 0.");
            }
            if ("CASH".equals(p.tender())) {
                cash = cash.add(value);
                continue;
            }
            other = other.add(value);
            if ("CREDIT".equals(p.tender())) {
                if (customer == null) {
                    throw bad("SALES_POS_CREDIT_NEEDS_CUSTOMER", at + "tender",
                            "Choose the customer to sell on credit.");
                }
                onCredit = onCredit.add(value);
            }
            if ("VOUCHER".equals(p.tender())) {
                String code = GiftVoucherRules.code(p.reference());
                if (code == null) {
                    throw bad("SALES_VOUCHER_CODE_INVALID", at + "reference", "Enter the 12 letters and digits on the gift voucher.");
                }
                vouchers.add(new VoucherPart(code, value, at + "reference"));
                // The whole code is as good as cash, so the bill keeps only its end.
                out.add(new PosBillStore.Payment(p.tender(), value, GiftVoucherRules.masked(code)));
                continue;
            }
            out.add(new PosBillStore.Payment(p.tender(), value, HeldBillRules.text(p.reference(), 40,
                    "SALES_POS_REFERENCE_INVALID", at + "reference", "reference"), terminal(tenantId, branchId, p, at)));
        }
        if (other.compareTo(total) > 0) {
            throw bad("SALES_POS_OVERPAID", "payments", "Only cash can be more than the bill: change is given in cash.");
        }
        BigDecimal tendered = cash.add(other);
        if (tendered.compareTo(total) < 0) {
            throw bad("SALES_POS_UNDERPAID", "payments", "The payments are less than the bill.");
        }
        BigDecimal change = tendered.subtract(total);
        BigDecimal kept = cash.subtract(change);
        if (kept.signum() < 0) {
            throw bad("SALES_POS_OVERPAID", "payments", "Only cash can be more than the bill: change is given in cash.");
        }
        if (kept.signum() > 0) {
            out.add(0, new PosBillStore.Payment("CASH", kept, null));
        }
        String label = out.stream().map(p -> labels.get(p.tender())).distinct().collect(Collectors.joining(" + "));
        if (label.isEmpty()) {
            label = labels.get("CASH");
        }
        return new Money(out, vouchers, tendered, change, onCredit, label.length() > 50 ? label.substring(0, 50) : label);
    }

    // ------------------------------------------------------------------ helpers

    private LocalDateTime now() {
        return LocalDateTime.now(clock.withZone(INDIA));
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    /** A batch sells while its expiry is after this: today's expired stock, plus the business's safety days. */
    private LocalDate lastBlockedDate() {
        return today().minusDays(1).plusDays(settings.number("stock.expiry_block_days"));
    }

    private static BigDecimal packRate(Batch b) {
        return b.sellingRate() == null ? b.mrp() : b.sellingRate();
    }

    List<BranchSummary> usableBranches(UUID tenantId) {
        UUID userId = TenantContext.userId().orElse(null);
        List<BranchSummary> all = branches.open(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, userId, all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    private UUID branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usableBranches(tenantId);
        if (wanted == null && usable.size() == 1) {
            return usable.get(0).id();
        }
        return usable.stream().map(BranchSummary::id).filter(id -> id.equals(wanted)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_BRANCH_NOT_FOUND",
                        "Choose one of the branches you work at.").setProperty("field", "branchId"));
    }

    private static final WalkIn NO_DETAILS = new WalkIn(null, null, null, null, false);

    /** POS-30: trimmed and checked; blanks become null. A saved customer's details stay on their record, not the bill. */
    private WalkIn walkIn(WalkIn wanted, CustomerRef customer) {
        if (wanted == null || customer != null) {
            return NO_DETAILS;
        }
        String mobile = blankToNull(wanted.mobile());
        String gender = blankToNull(wanted.gender());
        String address = HeldBillRules.text(wanted.address(), 300, "SALES_POS_WALKIN_INVALID", "walkIn.address", "address");
        if (mobile != null && !mobile.matches("[6-9][0-9]{9}")) {
            throw bad("SALES_POS_WALKIN_INVALID", "walkIn.mobile", "Enter a 10-digit mobile number.");
        }
        if (mobile != null && !wanted.consent()) {
            throw bad("SALES_POS_WALKIN_CONSENT_REQUIRED", "walkIn.consent",
                    "Ask the customer before saving their mobile number.");
        }
        if (wanted.age() != null && (wanted.age() < 0 || wanted.age() > 130)) {
            throw bad("SALES_POS_WALKIN_INVALID", "walkIn.age", "Enter an age from 0 to 130.");
        }
        if (gender != null && lookups.options("gender").stream().noneMatch(o -> o.code().equals(gender))) {
            throw bad("SALES_POS_WALKIN_INVALID", "walkIn.gender", "Choose a gender from the list.");
        }
        return new WalkIn(mobile, wanted.age(), gender, address, wanted.consent());
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private CustomerRef customer(UUID tenantId, UUID partyId) {
        if (partyId == null) {
            return null;
        }
        CustomerRef c = customers.find(tenantId, partyId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_POS_CUSTOMER_NOT_FOUND", "This customer doesn't exist.").setProperty("field", "partyId"));
        if (!c.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_CUSTOMER_INACTIVE",
                    c.name() + " is not active.").setProperty("field", "partyId");
        }
        return c;
    }

    private static BigDecimal quantity(String text, String field) {
        BigDecimal q = decimal(text, 4, field, "SALES_POS_QTY_INVALID", "Enter a quantity above 0.");
        if (q.signum() <= 0 || q.compareTo(MAX_QTY) >= 0) {
            throw bad("SALES_POS_QTY_INVALID", field, "Enter a quantity above 0.");
        }
        return q;
    }

    private static BigDecimal percent(String text, String field) {
        if (text == null || text.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal p = decimal(text, 2, field, "SALES_POS_DISCOUNT_INVALID",
                "Enter a discount from 0 to 100, with up to 2 decimals.");
        if (p.compareTo(HUNDRED) > 0) {
            throw bad("SALES_POS_DISCOUNT_INVALID", field, "Enter a discount from 0 to 100, with up to 2 decimals.");
        }
        return p;
    }

    private static BigDecimal decimal(String text, int places, String field, String code, String message) {
        if (text == null || !text.trim().matches("\\d{1,9}(\\.\\d{1," + places + "})?")) {
            throw bad(code, field, message);
        }
        return new BigDecimal(text.trim());
    }

    private static MarunthagamException bad(String code, String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static PosBill posted(PosBillStore.Posted p) {
        return new PosBill(p.id(), p.docNo(), p.docDate(), amount(p.grandTotal()), amount(p.tendered()),
                amount(p.changeDue()), p.paymentLabel(), true);
    }

    private static PosLineView view(PricedLine l) {
        PosMaths.Priced p = l.priced();
        return new PosLineView(l.item().id(), l.batch().id(), l.item().name(), l.item().packLabel(),
                l.item().manufacturerName(), l.item().hsnCode(), l.item().schedule(), l.batch().batchNo(),
                l.batch().expiryDate(), plain(p.stockPacks()), plain(l.looseQty()), amount(l.batch().mrp()),
                plain(p.unitRate()), plain(l.discountPct()), amount(p.itemDiscount()), amount(p.billDiscount()),
                amount(p.taxable()), plain(l.gstRate()), amount(p.cgst().add(p.sgst()).add(p.igst())),
                amount(p.cess()), amount(p.total()), amount(p.offerDiscount()));
    }

    private static PosServiceView view(PosBillStore.ServiceLine s) {
        return new PosServiceView(s.serviceId(), s.name(), s.sacCode(), plain(s.qty()), amount(s.rate()), amount(s.taxable()),
                plain(s.gstRate()), amount(s.cgst().add(s.sgst()).add(s.igst())), amount(s.total()));
    }

    private static PosTotals view(PosMaths.Totals t, BigDecimal services) {
        return new PosTotals(amount(t.gross()), amount(t.itemDiscount()), amount(t.billDiscount()),
                amount(t.taxable()), amount(t.cgst()), amount(t.sgst()), amount(t.igst()), amount(t.cess()),
                amount(t.roundOff()), amount(t.grandTotal()), amount(services), amount(t.offerDiscount()));
    }

    private static String cut(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    static String amount(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    private static Map<String, Object> snapshot(String docNo, PosMaths.Totals t, List<PosBillStore.Line> lines,
            Money money, List<PosBillStore.ServiceLine> services, List<Warning> warnings, List<String> missed,
            List<Offers.Applied> offers) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", docNo);
        m.put("grandTotal", amount(t.grandTotal()));
        m.put("paidBy", money.label());
        m.put("lines", lines.stream().map(l -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("item", l.itemName());
            line.put("batch", l.batchNo());
            line.put("qty", plain(l.qty()));
            if (l.fefoOverrideReason() != null) {
                line.put("fefoOverride", l.fefoOverrideReason());
            }
            if (l.convertedFromName() != null) {
                line.put("convertedFrom", l.convertedFromName());
            }
            return line;
        }).toList());
        if (!offers.isEmpty()) {
            m.put("offers", offers.stream().map(o -> o.name() + (o.couponCode() == null ? "" : " (" + o.couponCode() + ")") + ": " + amount(o.discount())).toList());
        }
        if (!services.isEmpty()) {
            m.put("services", services.stream().map(s -> s.name() + " x " + plain(s.qty())).toList());
        }
        if (!warnings.isEmpty()) {
            m.put("safetyConfirmed", warnings.stream().map(w -> w.kind().name() + ": " + String.join(", ", w.medicines())).toList());
        }
        if (!missed.isEmpty()) {
            m.put("missedOffline", missed);
        }
        return m;
    }
}
