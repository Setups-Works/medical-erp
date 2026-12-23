package com.setupsworks.meno.modules.sales.service;

import com.setupsworks.meno.modules.party.api.CustomerDues;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.approval.api.ApprovalGate;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.catalog.api.BillingItems;
import com.setupsworks.meno.modules.catalog.api.BillingItems.Item;
import com.setupsworks.meno.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.meno.modules.identity.api.BranchAccess;
import com.setupsworks.meno.modules.inventory.api.SaleStock;
import com.setupsworks.meno.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.meno.modules.party.api.CreditGate;
import com.setupsworks.meno.modules.party.api.CustomerLookup;
import com.setupsworks.meno.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.meno.modules.pricing.api.DiscountLimit;
import com.setupsworks.meno.modules.sales.api.PrescriptionCheck;
import com.setupsworks.meno.modules.sales.domain.HeldBillRules;
import com.setupsworks.meno.modules.sales.domain.PosMaths;
import com.setupsworks.meno.modules.sales.repository.PosBillStore;
import com.setupsworks.meno.common.gst.GstCalculator.PriceMode;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.meno.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.meno.modules.tenancy.api.LookupLists;
import com.setupsworks.meno.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.meno.modules.tenancy.api.SettingsFacade;
import com.setupsworks.meno.modules.sales.api.SalePosted;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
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
    private final com.setupsworks.meno.modules.inventory.api.StockReservations reservations;

    PosBillService(PosBillStore store, BillingItems items, SaleStock stock, TaxRateDirectory taxRates,
            DiscountLimit discounts, ApprovalGate approvals, PrescriptionCheck prescriptions, CustomerLookup customers, CreditGate credit, CustomerDues dues,
            BranchDirectory branches, BranchAccess branchAccess, BranchFiscalYear years, NumberSeriesFacade numbers,
            SettingsFacade settings, LookupLists lookups, PermissionChecker permissions, AuditRecorder audit,
            Clock clock,
            ApplicationEventPublisher events, com.setupsworks.meno.modules.inventory.api.StockReservations reservations) {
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
    }

    // ------------------------------------------------------------------ shapes (amounts and quantities as text)

    public record PosOption(String code, String label) {
    }

    public record PosOptions(List<PosOption> branches, List<PosOption> tenders, boolean looseSale, boolean fefoOverride,
            String maxDiscountPct, String upiId, List<PosOption> genders) {
    }

    public record PosBatch(UUID id, String batchNo, LocalDate expiryDate, String mrp, String rate, String onHandQty) {
    }

    public record PosItem(UUID id, String code, String name, String genericName, String composition,
            String manufacturerName, String packLabel, String unitsPerPack, String hsnCode, String schedule,
            String gstRate, boolean discontinued, boolean barcodeMatch, List<PosBatch> batches) {
    }

    /** One component of a bundle: how many packs go in one kit and the medicine with its sellable batches (CAT-26). */
    public record PosBundlePart(String qty, PosItem item) {
    }

    /** A bundle / kit found by name, code or barcode. Adding it to the bill adds one line per component, so stock comes off the components. {@code sellable}: every component has stock here. */
    public record PosBundle(UUID id, String code, String name, boolean barcodeMatch, boolean sellable, List<PosBundlePart> parts) {
    }

    public record PosItems(List<PosItem> items, List<PosBundle> bundles) {
    }

    public record NewLine(UUID itemId, UUID batchId, String qty, String looseQty, String discountPct,
            String fefoReason) {
    }

    public record NewPayment(String tender, String amount, String reference) {
    }

    /** POS-30: optional details of a walk-in, stored on the bill. A mobile needs the person's consent. */
    public record WalkIn(String mobile, Integer age, String gender, String address, boolean consent) {
    }

    public record NewBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId,
            String billDiscountPct, List<NewLine> lines, List<NewPayment> payments, WalkIn walkIn) {

        public NewBill(UUID branchId, UUID partyId, String customerName, UUID prescriptionId,
            String billDiscountPct, List<NewLine> lines, List<NewPayment> payments) {
            this(branchId, partyId, customerName, prescriptionId, billDiscountPct, lines, payments, null);
        }
    }

    public record PosLineView(UUID itemId, UUID batchId, String itemName, String packLabel, String manufacturerName,
            String hsnCode, String schedule, String batchNo, LocalDate expiryDate, String qty, String looseQty,
            String mrp, String rate, String discountPct, String discount, String billDiscount, String taxable,
            String gstRate, String gst, String cess, String total) {
    }

    public record PosTotals(String subTotal, String itemDiscount, String billDiscount, String taxable, String cgst,
            String sgst, String igst, String cess, String roundOff, String grandTotal) {
    }

    public record PosQuote(List<PosLineView> lines, PosTotals totals) {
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
        return new PosOptions(usable, tenders, settings.flag("pricing.loose_sale"), permissions.has(FEFO_OVERRIDE),
                String.valueOf(settings.number("pricing.max_discount_percent")), settings.text("invoice.upi_id"),
                lookups.options("gender").stream().map(o -> new PosOption(o.code(), o.label())).toList());
    }

    @Transactional(readOnly = true)
    public PosItems search(UUID branchId, String q) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        String text = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (text.length() < 2) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "SALES_POS_SEARCH_TOO_SHORT",
                    "Type at least 2 letters to search.").setProperty("field", "q");
        }
        UUID branch = branch(tenantId, branchId);
        List<Item> found = items.search(tenantId, text, 10);
        List<BillingItems.Bundle> kits = items.searchBundles(tenantId, text, 5);
        Map<UUID, Item> parts = items.find(tenantId, kits.stream().flatMap(k -> k.parts().stream()).map(BillingItems.BundlePart::itemId).distinct().toList())
                .stream().collect(Collectors.toMap(Item::id, i -> i));
        List<UUID> stockOf = java.util.stream.Stream.concat(found.stream().map(Item::id), parts.keySet().stream()).distinct().toList();
        Map<UUID, List<Batch>> batches = stock.sellable(tenantId, branch, stockOf, lastBlockedDate()).stream().collect(Collectors.groupingBy(Batch::itemId));
        LocalDate today = today();
        List<PosBundle> bundles = kits.stream().map(k -> {
            List<PosBundlePart> ps = k.parts().stream().filter(p -> parts.containsKey(p.itemId()))
                    .map(p -> new PosBundlePart(plain(p.qty()), posItem(parts.get(p.itemId()), batches, today))).toList();
            // Sellable when every component has a batch holding at least one kit's worth.
            boolean sellable = ps.size() == k.parts().size() && k.parts().stream().allMatch(p -> batches.getOrDefault(p.itemId(), List.of()).stream()
                    .anyMatch(b -> b.onHandQty().compareTo(p.qty()) >= 0));
            return new PosBundle(k.id(), k.code(), k.name(), k.barcodeMatch(), sellable, ps);
        }).toList();
        return new PosItems(found.stream().map(i -> posItem(i, batches, today)).toList(), bundles);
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

    /** POS-16: medicines with the same salts, strength and form, those with stock at this branch first. */
    @Transactional(readOnly = true)
    public PosItems substitutes(UUID branchId, UUID itemId) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        if (items.find(tenantId, List.of(itemId)).isEmpty()) {
            throw new MenoException(HttpStatus.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                    "This medicine doesn't exist or is not active.");
        }
        List<PosItem> out = priced(tenantId, branch(tenantId, branchId), items.substitutes(tenantId, itemId, 20));
        return new PosItems(out.stream().sorted(java.util.Comparator.comparing((PosItem i) -> i.batches().isEmpty())).toList(), List.of());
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
        return found.stream().map(i -> posItem(i, batches, today)).toList();
    }

    private PosItem posItem(Item i, Map<UUID, List<Batch>> batches, LocalDate today) {
        return new PosItem(i.id(), i.code(), i.name(), i.genericName(), i.composition(), i.manufacturerName(), i.packLabel(), plain(i.unitsPerPack()),
                i.hsnCode(), i.schedule(),
                i.hsnCode() == null ? null : taxRates.forHsn(i.hsnCode(), today).map(r -> plain(r.rate())).orElse(null),
                i.discontinued(), i.barcodeMatch(),
                batches.getOrDefault(i.id(), List.of()).stream().map(b -> new PosBatch(b.id(), b.batchNo(), b.expiryDate(), amount(b.mrp()), amount(packRate(b)),
                        plain(b.onHandQty()))).toList());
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
            return batches.isEmpty() ? l : new NewLine(l.itemId(), batches.get(0).id(), l.qty(), l.looseQty(), l.discountPct(), l.fefoReason());
        }).toList();
        return new NewBill(bill.branchId(), bill.partyId(), bill.customerName(), bill.prescriptionId(), bill.billDiscountPct(), lines, bill.payments(), bill.walkIn());
    }

    @Transactional(readOnly = true)
    public PosQuote quote(NewBill bill, UUID approvalKey) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        Priced priced = price(tenantId, branch(tenantId, bill.branchId()), bill, approvalKey);
        return new PosQuote(priced.lines().stream().map(PosBillService::view).toList(), view(priced.totals()));
    }

    // ------------------------------------------------------------------ post

    @Transactional
    public PosBill post(NewBill bill, UUID idempotencyKey) {
        return post(bill, idempotencyKey, today());
    }

    /** A bill issued offline earlier is dated that day: its number and financial year follow that date. */
    @Transactional
    public PosBill post(NewBill bill, UUID idempotencyKey, LocalDate docDate) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow(() -> new MenoException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Sign in again to continue."));
        UUID branchId = branch(tenantId, bill.branchId());
        PosBillStore.Posted earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
        if (earlier != null) {
            if (!earlier.branchId().equals(branchId)) {
                throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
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
        Priced priced = price(tenantId, branchId, bill, idempotencyKey);
        PosMaths.Totals t = priced.totals();
        prescriptions.enforce(branchId, priced.lines().stream().map(l -> l.item().id()).distinct().toList(),
                bill.prescriptionId());
        Money money = money(bill.payments(), t.grandTotal(), customer);
        UUID id = Uuids.v7();
        if (money.credit().signum() > 0) {
            CreditGate.Decision d = credit.enforce(tenantId, customer.id(), dues.of(tenantId, customer.id()).outstanding(),
                    BigDecimal.ZERO, money.credit(), id);
            if (!d.allowed()) {
                throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CREDIT_LIMIT_EXCEEDED",
                        d.refusal(customer.name()))
                        .setProperty("field", "payments");
            }
        }
        BranchFiscalYear.YearRef year = years.on(branchId, docDate).orElseThrow(() -> new MenoException(
                HttpStatus.CONFLICT, "SALES_POS_NO_FINANCIAL_YEAR",
                "There is no financial year for today. Ask the owner to add it."));
        // Allocated last: a refused bill rolls the whole transaction back, so the series has no gap.
        String docNo = numbers.next(branchId, SERIES, year.id(), null).number();

        List<PosBillStore.Line> lines = new ArrayList<>();
        List<SaleStock.Take> takes = new ArrayList<>();
        int no = 1;
        for (PricedLine l : priced.lines()) {
            UUID lineId = Uuids.v7();
            PosMaths.Priced p = l.priced();
            lines.add(new PosBillStore.Line(lineId, no++, l.item().id(), l.item().name(), l.batch().id(),
                    l.batch().batchNo(), l.batch().expiryDate(), p.stockPacks(), l.looseQty(), l.batch().mrp(),
                    p.unitRate(), l.discountPct(), p.itemDiscount().add(p.billDiscount()), p.billDiscount(),
                    l.gstRate(), l.cessRate(), p.taxable(), p.cgst(), p.sgst(), p.igst(), p.cess(), p.total(),
                    l.item().hsnCode(), l.item().manufacturerName(), l.item().packLabel(), l.item().schedule(),
                    l.fefoReason()));
            takes.add(new SaleStock.Take(lineId, l.batch().id(), p.stockPacks()));
        }
        try {
            store.insert(tenantId, new PosBillStore.Header(id, branchId, companyId, year.id(), docNo, docDate,
                    customer == null ? null : customer.id(), customerName, money.label(), bill.prescriptionId(),
                    t.gross(), t.itemDiscount().add(t.billDiscount()), t.billDiscount(), t.taxable(), t.cgst(),
                    t.sgst(), t.igst(), t.cess(), t.roundOff(), t.grandTotal(), money.tendered(), money.change(),
                    idempotencyKey, walkIn.mobile(), walkIn.age(), walkIn.gender(), walkIn.address()), lines, money.payments(), userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_IDEMPOTENCY_IN_PROGRESS",
                    "This bill is already being saved. Try again in a moment.");
        }
        stock.sell(tenantId, branchId, id, takes, userId);
        events.publishEvent(new SalePosted(tenantId, id));
        if (bill.prescriptionId() != null) {
            prescriptions.attach(bill.prescriptionId(), id, docNo);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_INVOICE, id, "Billed " + docNo)
                .after(snapshot(docNo, t, lines, money)));
        return new PosBill(id, docNo, docDate, amount(t.grandTotal()), amount(money.tendered()), amount(money.change()),
                money.label(), false);
    }

    // ------------------------------------------------------------------ pricing

    private record PricedLine(Item item, Batch batch, BigDecimal looseQty, BigDecimal discountPct, BigDecimal gstRate,
            BigDecimal cessRate, String fefoReason, PosMaths.Priced priced) {
    }

    private record Priced(List<PricedLine> lines, PosMaths.Totals totals) {
    }

    private Priced price(UUID tenantId, UUID branchId, NewBill bill, UUID approvalKey) {
        if (bill.lines() == null || bill.lines().isEmpty()) {
            throw bad("SALES_POS_LINES_REQUIRED", "lines", "Add at least one medicine to the bill.");
        }
        if (bill.lines().size() > MAX_LINES) {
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
        Map<UUID, BigDecimal> taken = new HashMap<>();
        Map<UUID, BigDecimal> soldOfItem = new HashMap<>();
        boolean reservedBlocksSale = settings.flag("stock.reserved_blocks_sale");
        List<PricedLine> out = new ArrayList<>();
        for (int i = 0; i < bill.lines().size(); i++) {
            NewLine l = bill.lines().get(i);
            String at = "lines[" + i + "].";
            Item item = found.get(l.itemId());
            if (item == null) {
                throw new MenoException(HttpStatus.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                        "This medicine doesn't exist or is not active.").setProperty("field", at + "itemId");
            }
            List<Batch> batches = byItem.getOrDefault(l.itemId(), List.of());
            Batch batch = batches.stream().filter(b -> b.id().equals(l.batchId())).findFirst()
                    .orElseThrow(() -> new MenoException(HttpStatus.UNPROCESSABLE_ENTITY,
                            "SALES_POS_BATCH_NOT_SELLABLE",
                            "This batch of " + item.name() + " can't be sold here (no stock, expired or blocked).")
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
                    throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_DISCOUNT_ABOVE_LIMIT",
                            "The discount on " + item.name() + " is above your limit of " + plain(max) + "%.")
                            .setProperty("field", at + "discountPct");
                }
            }
            TaxRateDirectory.Rate rate = item.hsnCode() == null ? null
                    : taxRates.forHsn(item.hsnCode(), today).orElse(null);
            if (rate == null) {
                throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_TAX_RATE_MISSING",
                        "There is no GST rate for " + item.name() + ". Set its HSN code and rate first.")
                        .setProperty("field", at + "itemId");
            }
            // Counter sales stay in the branch's state: the goods are handed over at the counter (GST-01).
            PosMaths.Priced p = PosMaths.price(new PosMaths.Line(packRate(batch), batch.mrp(), item.unitsPerPack(),
                    qty, loose, pct, billPct, rate.rate(), rate.cess()), mode, true);
            if (p.aboveMrp()) {
                throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_ABOVE_MRP",
                        item.name() + " would be billed above its MRP.").setProperty("field", at + "batchId");
            }
            if (reservedBlocksSale) {
                // INV-17: only what is not reserved can be sold (on hand of the sellable batches less the claims on the medicine at this branch).
                BigDecimal sold = soldOfItem.merge(item.id(), p.stockPacks(), BigDecimal::add);
                BigDecimal onHand = batches.stream().map(Batch::onHandQty).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal available = onHand.subtract(reservations.reservedQty(tenantId, branchId, item.id()));
                if (sold.subtract(available).compareTo(ROUNDING_SLACK) > 0) {
                    throw new MenoException(HttpStatus.CONFLICT, "SALES_POS_STOCK_RESERVED", item.name() + ": only " + plain(available.max(BigDecimal.ZERO)) + " is available, the rest is reserved for an order or a held bill.")
                            .setProperty("field", at + "qty");
                }
            }
            BigDecimal soFar = taken.merge(batch.id(), p.stockPacks(), BigDecimal::add);
            if (soFar.subtract(batch.onHandQty()).compareTo(ROUNDING_SLACK) > 0) {
                throw new MenoException(HttpStatus.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "Batch " + batch.batchNo() + " has only " + plain(batch.onHandQty()) + " left.")
                        .setProperty("field", at + "qty");
            }
            out.add(new PricedLine(item, batch, loose, pct, rate.rate(), rate.cess(),
                    fefo(l.fefoReason(), batch, batches.get(0), item, at), p));
        }
        return new Priced(out, PosMaths.totals(out.stream().map(PricedLine::priced).toList(),
                settings.flag("pricing.round_grand_total")));
    }

    /** INV-03 / INV-18: passing over the earliest expiry needs the permission and a reason. */
    private String fefo(String reason, Batch chosen, Batch first, Item item, String at) {
        if (!chosen.expiryDate().isAfter(first.expiryDate()) || !settings.flag("stock.fefo_default")) {
            return null;
        }
        String text = HeldBillRules.text(reason, 200, "SALES_POS_FEFO_REASON_INVALID", at + "fefoReason", "reason");
        if (text == null) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_FEFO_REASON_REQUIRED",
                    "An earlier-expiry batch of " + item.name() + " is in stock. Say why you are passing it over.")
                    .setProperty("field", at + "fefoReason");
        }
        permissions.require(FEFO_OVERRIDE);
        return text;
    }

    // ------------------------------------------------------------------ payments (POS-07)

    private record Money(List<PosBillStore.Payment> payments, BigDecimal tendered, BigDecimal change,
            BigDecimal credit, String label) {
    }

    private Money money(List<NewPayment> wanted, BigDecimal total, CustomerRef customer) {
        List<NewPayment> list = wanted == null ? List.of() : wanted;
        Map<String, String> labels = lookups.options("pos_tender").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal other = BigDecimal.ZERO;
        BigDecimal onCredit = BigDecimal.ZERO;
        List<PosBillStore.Payment> out = new ArrayList<>();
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
            out.add(new PosBillStore.Payment(p.tender(), value, HeldBillRules.text(p.reference(), 40,
                    "SALES_POS_REFERENCE_INVALID", at + "reference", "reference")));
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
        return new Money(out, tendered, change, onCredit, label.length() > 50 ? label.substring(0, 50) : label);
    }

    // ------------------------------------------------------------------ helpers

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

    private List<BranchSummary> usableBranches(UUID tenantId) {
        UUID userId = TenantContext.userId().orElse(null);
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, userId, all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    private UUID branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usableBranches(tenantId);
        if (wanted == null && usable.size() == 1) {
            return usable.get(0).id();
        }
        return usable.stream().map(BranchSummary::id).filter(id -> id.equals(wanted)).findFirst()
                .orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND, "SALES_POS_BRANCH_NOT_FOUND",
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
        CustomerRef c = customers.find(tenantId, partyId).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "SALES_POS_CUSTOMER_NOT_FOUND", "This customer doesn't exist.").setProperty("field", "partyId"));
        if (!c.active()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_POS_CUSTOMER_INACTIVE",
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

    private static MenoException bad(String code, String field, String message) {
        return new MenoException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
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
                amount(p.cess()), amount(p.total()));
    }

    private static PosTotals view(PosMaths.Totals t) {
        return new PosTotals(amount(t.gross()), amount(t.itemDiscount()), amount(t.billDiscount()),
                amount(t.taxable()), amount(t.cgst()), amount(t.sgst()), amount(t.igst()), amount(t.cess()),
                amount(t.roundOff()), amount(t.grandTotal()));
    }

    private static String amount(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    private static Map<String, Object> snapshot(String docNo, PosMaths.Totals t, List<PosBillStore.Line> lines,
            Money money) {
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
            return line;
        }).toList());
        return m;
    }
}
