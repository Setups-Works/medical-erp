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

import com.setupsworks.marunthagam.common.error.ErrorKind;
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
import com.setupsworks.marunthagam.modules.sales.domain.CounterBill;
import com.setupsworks.marunthagam.modules.sales.domain.CounterChoices;
import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucherRules;
import com.setupsworks.marunthagam.modules.sales.domain.HeldBillRules;
import com.setupsworks.marunthagam.modules.sales.domain.PosMaths;
import com.setupsworks.marunthagam.modules.sales.domain.PricedLine;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.domain.SalePharmacist;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.domain.SalesPayment;
import com.setupsworks.marunthagam.modules.sales.domain.SalesServiceLine;
import com.setupsworks.marunthagam.modules.sales.domain.SellerTax;
import com.setupsworks.marunthagam.modules.sales.domain.ServiceItem;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosBillRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.PosConvertLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBluetoothPrinterResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBundlePartResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosBundleResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosConversionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosConversionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosItemResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosItemsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastBillResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosLastRatesResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosOptionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.PosBillMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.CardTerminalRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalePharmacistRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.ServiceItemRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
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

    private final SalesInvoiceRepository invoices;
    private final PosBillMapper mapper;
    private final SaleBranchRepository saleBranches;
    private final SalePharmacistRepository pharmacists;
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

    PosBillService(SalesInvoiceRepository invoices, PosBillMapper mapper, SaleBranchRepository saleBranches, SalePharmacistRepository pharmacists, BillingItems items, SaleStock stock, TaxRateDirectory taxRates,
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
        this.invoices = invoices;
        this.mapper = mapper;
        this.saleBranches = saleBranches;
        this.pharmacists = pharmacists;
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

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PosOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        List<PosOptionResponse> usable = usableBranches(tenantId).stream()
                .map(b -> new PosOptionResponse(b.id().toString(), b.name())).toList();
        List<PosOptionResponse> tenders = lookups.options("pos_tender").stream()
                .map(mapper::toOption).toList();
        List<SalePharmacist> people = pharmacists.findActive(tenantId);
        UUID me = TenantContext.userId().orElse(null);
        return new PosOptionsResponse(usable, tenders, settings.flag("pricing.loose_sale"), permissions.has(FEFO_OVERRIDE),
                String.valueOf(settings.number("pricing.max_discount_percent")), settings.text("invoice.upi_id"),
                lookups.options("gender").stream().map(mapper::toOption).toList(),
                permissions.has(CONVERT), permissions.has(ServiceItemService.MANAGE),
                settings.option("compliance.safety_warnings"), mayConfirmSafety(),
                tenants.displayName(tenantId).orElse(null), facts.healthConsentText().orElse(null),
                new PosBluetoothPrinterResponse(printer.services(), printer.characteristics(), printer.chunkBytes(), printer.chunkPauseMs(), printer.columns()),
                people.stream().map(mapper::toPharmacist).toList(),
                people.stream().filter(p -> me != null && me.equals(p.getUserId())).map(SalePharmacist::getId).findFirst().orElse(null),
                terminals.findInOrder(tenantId).stream().filter(CardTerminal::isActive)
                        .map(mapper::toTerminal).toList());
    }

    /** Settings under which anyone who bills may go on. */
    private static final Set<String> NO_PHARMACIST = Set.of(SAFETY_OFF, "BILLER");

    /** Whose word is enough for a safety warning is the business's choice (CMP-13). */
    private boolean mayConfirmSafety() {
        return NO_PHARMACIST.contains(settings.option("compliance.safety_warnings")) || permissions.has(CONFIRM_SAFETY);
    }

    @Transactional(readOnly = true)
    public PosItemsResponse search(UUID branchId, String q) {
        UUID tenantId = TenantContext.requireTenantId();
        String text = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (text.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_POS_SEARCH_TOO_SHORT",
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
        List<PosBundleResponse> bundles = kits.stream().map(k -> {
            List<PosBundlePartResponse> ps = k.parts().stream().filter(p -> parts.containsKey(p.itemId()))
                    .map(p -> new PosBundlePartResponse(SalesText.plain(p.qty()), explained(posItem(parts.get(p.itemId()), batches, today, seller), listed).on(racks.get(p.itemId())))).toList();
            // Sellable when every component has a batch holding at least one kit's worth.
            boolean sellable = ps.size() == k.parts().size() && k.parts().stream().allMatch(p -> batches.getOrDefault(p.itemId(), List.of()).stream()
                    .anyMatch(b -> b.onHandQty().compareTo(p.qty()) >= 0));
            return new PosBundleResponse(k.id(), k.code(), k.name(), k.barcodeMatch(), sellable, ps);
        }).toList();
        return new PosItemsResponse(found.stream().map(i -> explained(posItem(i, batches, today, seller), listed).on(racks.get(i.id()))).toList(), bundles, similar && !found.isEmpty());
    }

    // ------------------------------------------------------------------ counter lookups

    /** POS-16, POS-24: the same salts, strength and form, in stock first, then by the business's expiry and margin weights. */
    @Transactional(readOnly = true)
    public PosItemsResponse substitutes(UUID branchId, UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (items.find(tenantId, List.of(itemId)).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                    "This medicine doesn't exist or is not active.");
        }
        return new PosItemsResponse(substitutesOf(tenantId, branch(tenantId, branchId), itemId).stream().map(Substitute::shown).toList(), List.of(), false);
    }

    /** {@code first} null: no stock. */
    private record Substitute(Item item, Batch first, BigDecimal margin, PosItemResponse shown) {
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

    @Transactional(readOnly = true)
    public PosConversionsResponse conversions(UUID wantedBranch, List<PosConvertLineRequest> lines) {
        permissions.require(CREATE); // and sales.bill.convert, on the endpoint
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = branch(tenantId, wantedBranch);
        List<UUID> ids = lines.stream().map(PosConvertLineRequest::itemId).distinct().toList();
        Map<UUID, Item> found = items.find(tenantId, ids).stream().collect(Collectors.toMap(Item::id, Function.identity()));
        Map<UUID, Batch> batches = stock.sellable(tenantId, branchId, ids, lastBlockedDate()).stream()
                .collect(Collectors.toMap(Batch::id, Function.identity()));
        Set<UUID> keep = settings.flag("pricing.convert_prescription_items") ? Set.of() : facts.needPrescription(found.keySet());
        boolean loose = settings.flag("pricing.loose_sale");
        boolean seesMargin = permissions.has(MARGIN);
        Map<UUID, BigDecimal> left = new HashMap<>();
        List<PosConversionResponse> out = new ArrayList<>();
        BigDecimal saved = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            PosConvertLineRequest l = lines.get(i);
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
            out.add(new PosConversionResponse(i, from.id(), from.name(), best.shown(), best.first().id(), SalesText.plain(swap.qty()), SalesText.plain(swap.looseQty()),
                    SalesText.amount(swap.saving()), seesMargin ? SalesText.plain(best.margin()) : null));
        }
        return new PosConversionsResponse(out, SalesText.amount(saved), found.values().stream().filter(x -> keep.contains(x.id())).map(Item::name).sorted().toList());
    }

    /** POS-17: the customer's last bill with today's stock of each line, so it can be billed again. */
    @Transactional(readOnly = true)
    public PosLastBillResponse lastBill(UUID branchId, UUID partyId) {
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, partyId);
        SalesInvoice last = invoices.findFirstByTenantIdAndPartyIdAndStatusOrderByPostedAtDescIdDesc(tenantId, partyId, SalesInvoiceStatus.POSTED).orElse(null);
        // A bill of services only has nothing the counter can bill again.
        if (last == null || last.getLines().isEmpty()) {
            return new PosLastBillResponse(null, null, List.of());
        }
        Map<UUID, PosItemResponse> now = priced(tenantId, branch(tenantId, branchId),
                items.find(tenantId, last.getLines().stream().map(l -> l.getGoods().itemId()).distinct().toList()))
                .stream().collect(Collectors.toMap(PosItemResponse::id, Function.identity()));
        return new PosLastBillResponse(last.getDocNo(), last.getDocDate(),
                last.getLines().stream().map(l -> mapper.toLastLine(l, now.get(l.getGoods().itemId()))).toList());
    }

    /** MKT-05: what this customer last paid for each of the medicines on the bill. */
    @Transactional(readOnly = true)
    public PosLastRatesResponse lastRates(UUID partyId, List<UUID> itemIds) {
        UUID tenantId = TenantContext.requireTenantId();
        customer(tenantId, partyId);
        if (itemIds.isEmpty() || itemIds.size() > MAX_LINES) {
            throw bad("SALES_POS_TOO_MANY_LINES", "itemId", "Ask about 1 to " + MAX_LINES + " medicines.");
        }
        return new PosLastRatesResponse(invoices.findLastRates(tenantId, partyId, itemIds).stream().map(mapper::toLastRate).toList());
    }

    private List<PosItemResponse> priced(UUID tenantId, UUID branchId, List<Item> found) {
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

    private static PosItemResponse explained(PosItemResponse item, List<ProhibitedStock.Entry> listed) {
        return ProhibitedStock.covering(listed, item.id(), null)
                .map(e -> item.blocked(refusal(item.name(), e))).orElse(item);
    }

    private static String refusal(String name, ProhibitedStock.Entry entry) {
        return name + " " + entry.reason() + ", so it can't be sold.";
    }

    private PosItemResponse posItem(Item i, Map<UUID, List<Batch>> batches, LocalDate today, SellerTax seller) {
        return posItem(i, batches, today, seller, null);
    }

    /** MKT-07: the near-expiry discount, held to the person's own limit; null when none applies. */
    private String suggestedDiscount(Item item, Batch batch, LocalDate today) {
        if (!settings.flag("pricing.near_expiry_discount_enabled")
                || batch.expiryDate().isAfter(today.plusDays(settings.number("stock.near_expiry_days")))) {
            return null;
        }
        BigDecimal pct = BigDecimal.valueOf(settings.number("pricing.near_expiry_discount_percent")).min(discounts.maximumPct(item.id(), null));
        return pct.signum() > 0 ? SalesText.plain(pct) : null;
    }

    private PosItemResponse posItem(Item i, Map<UUID, List<Batch>> batches, LocalDate today, SellerTax seller, BigDecimal margin) {
        return new PosItemResponse(i.id(), i.code(), i.name(), i.genericName(), i.composition(), i.manufacturerName(), i.packLabel(), SalesText.plain(i.unitsPerPack()),
                i.hsnCode(), i.schedule(),
                i.hsnCode() == null ? null : taxRates.forHsn(i.hsnCode(), today).map(r -> SalesText.plain(seller.rate(r.rate()))).orElse(null),
                i.discontinued(), i.barcodeMatch(),
                batches.getOrDefault(i.id(), List.of()).stream().map(b -> mapper.toBatch(b, packRate(b), suggestedDiscount(i, b, today))).toList(), SalesText.plain(margin), null, null);
    }

    /**
     * Gives every line that names no batch the earliest-expiry sellable batch of its medicine, as the counter's FEFO default would
     * (POS-19: a quotation is made and converted without choosing batches). A medicine with nothing sellable keeps no batch and is
     * refused by the pricing with the counter's own message. One batch must cover the line; splitting across batches is not done.
     */
    @Transactional(readOnly = true)
    public CounterBill withEarliestBatches(CounterBill bill) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = branch(tenantId, bill.branchId());
        List<UUID> itemIds = bill.lines().stream().map(CounterBill.Line::itemId).distinct().toList();
        Map<UUID, List<Batch>> byItem = stock.sellable(tenantId, branchId, itemIds, lastBlockedDate()).stream().collect(Collectors.groupingBy(Batch::itemId));
        List<CounterBill.Line> lines = bill.lines().stream().map(l -> {
            if (l.batchId() != null) {
                return l;
            }
            List<Batch> batches = byItem.getOrDefault(l.itemId(), List.of());
            return batches.isEmpty() ? l : new CounterBill.Line(l.itemId(), batches.get(0).id(), l.qty(), l.looseQty(), l.discountPct(), l.fefoReason(), l.convertedFromItemId());
        }).toList();
        return bill.withLines(lines);
    }

    @Transactional(readOnly = true)
    public PosQuoteResponse quote(PosBillRequest in, UUID approvalKey) {
        return quote(mapper.toBill(in), approvalKey);
    }

    /** For a quotation too, so it asks for the permission itself. */
    @Transactional(readOnly = true)
    public PosQuoteResponse quote(CounterBill bill, UUID approvalKey) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        Priced priced = price(tenantId, branch(tenantId, bill.branchId()), bill, approvalKey, now(), true);
        return new PosQuoteResponse(priced.lines().stream().map(mapper::toLine).toList(), mapper.toTotals(priced.totals(), priced.servicesTotal()),
                priced.services().stream().map(mapper::toService).toList(), priced.interState(),
                priced.offers().applied().stream().map(mapper::toOffer).toList(),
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
    public PosBillResponse post(PosBillRequest in, UUID idempotencyKey) {
        return post(mapper.toBill(in), idempotencyKey);
    }

    /** For a converted quotation too, so posting asks for the permission itself. */
    @Transactional
    public PosBillResponse post(CounterBill bill, UUID idempotencyKey) {
        return post(bill, idempotencyKey, now(), true, null, null);
    }

    /**
     * A bill issued offline earlier is dated that day: its number, financial year and offers follow that moment. Its number
     * is {@code printed}, or the branch's next when null. With a {@code counterTotal} it is refused with {@code SALES_POS_OFFLINE_TOTAL_MISMATCH} when the server
     * does not come to the total the counter took from the customer.
     */
    @Transactional
    public PosBillResponse post(CounterBill bill, UUID idempotencyKey, Instant issuedAt, BigDecimal counterTotal, CounterBill.OfflineNumber printed) {
        return post(bill, idempotencyKey, LocalDateTime.ofInstant(issuedAt, INDIA), false, counterTotal, printed);
    }

    /**
     * {@code atCounter} false: the medicines were already handed over offline, so nobody can confirm a safety warning or
     * ask the patient's name any more. What was missed goes in the audit entry instead of blocking the bill.
     */
    private PosBillResponse post(CounterBill bill, UUID idempotencyKey, LocalDateTime issuedAt, boolean atCounter, BigDecimal counterTotal,
            CounterBill.OfflineNumber printed) {
        LocalDate docDate = issuedAt.toLocalDate();
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        UUID branchId = branch(tenantId, bill.branchId());
        // The same key twice at once: the second waits here and then finds the first one's bill.
        invoices.lockKey("sales-invoice:" + tenantId + ":" + idempotencyKey);
        SalesInvoice earlier = invoices.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
        if (earlier != null) {
            if (!earlier.getBranchId().equals(branchId)) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                        "This request was already used for a different bill.");
            }
            return mapper.toBill(earlier, true);
        }
        UUID companyId = saleBranches.findByTenantIdAndId(tenantId, branchId).orElseThrow().getCompanyId();
        CustomerRef customer = customer(tenantId, bill.partyId());
        String customerName = customer != null ? customer.name()
                : HeldBillRules.text(bill.customerName(), HeldBillRules.CUSTOMER_NAME_MAX,
                        "SALES_POS_CUSTOMER_NAME_INVALID", "customerName", "customer name");
        CounterBill.WalkIn walkIn = walkIn(bill.walkIn(), customer);
        Priced priced = price(tenantId, branchId, bill, idempotencyKey, issuedAt, atCounter);
        if (atCounter && priced.offers().couponProblem() != null) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_COUPON_NOT_USED", priced.offers().couponProblem()).setProperty("field", "couponCode");
        }
        PosMaths.Totals t = priced.totals();
        if (counterTotal != null && counterTotal.compareTo(t.grandTotal()) != 0) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_OFFLINE_TOTAL_MISMATCH",
                    "The counter billed ₹" + SalesText.amount(counterTotal) + " offline but the server comes to ₹" + SalesText.amount(t.grandTotal())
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
        SalesInvoice.Dispenser dispenser = dispenser(tenantId, branchId, bill.pharmacistId(), atCounter);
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
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CREDIT_LIMIT_EXCEEDED",
                        d.refusal(customer.name()))
                        .setProperty("field", "payments");
            }
        }
        BranchFiscalYear.YearRef year = years.on(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.CONFLICT, "SALES_POS_NO_FINANCIAL_YEAR",
                "There is no financial year for today. Ask the owner to add it."));
        // Allocated last: a refused bill rolls the whole transaction back, so the series has no gap.
        if (printed != null && invoices.existsByTenantIdAndBranchIdAndFyIdAndDocNo(tenantId, branchId, year.id(), printed.docNo())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_POS_OFFLINE_NUMBER_USED",
                    "Bill number " + printed.docNo() + " is already on another bill.");
        }
        String docNo = (printed == null ? numbers.next(branchId, SERIES, year.id(), null)
                : numbers.issued(branchId, SERIES, year.id(), printed.deviceId(), printed.docNo())).number();

        Instant now = clock.instant();
        SalesInvoice.WalkIn person = walkIn == NO_DETAILS ? null
                : new SalesInvoice.WalkIn(walkIn.mobile(), walkIn.age(), walkIn.gender(), walkIn.address(), walkIn.mobile() == null ? null : now);
        SalesInvoice saved = SalesInvoice.counterBill(id, tenantId, new SalesInvoice.Place(branchId, companyId, year.id(), docNo, docDate),
                new SalesInvoice.Buyer(customer == null ? null : customer.id(), customerName, priced.customerGstin(), priced.placeOfSupply(), person),
                new SalesInvoice.Prescribed(bill.prescriptionId(), doctor == null ? null : doctor.id(), doctor == null ? null : doctor.name()),
                new SalesInvoice.Totals(t.gross(), t.itemDiscount().add(t.offerDiscount()).add(t.billDiscount()), t.billDiscount(), t.offerDiscount(),
                        priced.servicesTotal(), t.taxable(), t.cgst(), t.sgst(), t.igst(), t.cess(), t.roundOff(), t.grandTotal(), money.tendered(), money.change()),
                money.label(), new SalesInvoice.Tax(!priced.seller().chargesTax(), priced.seller().composition()), dispenser, idempotencyKey, userId, now);
        List<SaleStock.Take> takes = new ArrayList<>();
        for (PricedLine l : priced.lines()) {
            UUID lineId = Uuids.v7();
            saved.addLine(lineId, mapper.toGoods(l), new SalesLine.Quantity(l.priced().stockPacks(), l.looseQty()), mapper.toAmounts(l),
                    new SalesLine.Switched(l.fefoReason(), l.convertedFrom() == null ? null : l.convertedFrom().id(),
                            l.convertedFrom() == null ? null : l.convertedFrom().name()));
            takes.add(new SaleStock.Take(lineId, l.batch().id(), l.priced().stockPacks(), l.fefoReason()));
        }
        priced.services().forEach(saved::addService);
        money.payments().forEach(saved::addPayment);
        warnings.forEach(w -> saved.addSafetyAck(w.kind().name(), cut(String.join(", ", w.medicines()), 500)));
        save(saved);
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
                .after(snapshot(docNo, t, priced.lines(), money, priced.services(), warnings, missed, priced.offers().applied())));
        return mapper.toBill(saved, false);
    }

    private void save(SalesInvoice bill) {
        try {
            invoices.saveAndFlush(bill);
        } catch (DataIntegrityViolationException e) {
            // Two computers' bills with one number at the same moment: the sender tries again and is told which it was.
            if (e.getCause() instanceof ConstraintViolationException c && c.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_IDEMPOTENCY_IN_PROGRESS",
                        "This bill is already being saved. Try again in a moment.");
            }
            throw e;
        }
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
    private SalesInvoice.Dispenser dispenser(UUID tenantId, UUID branchId, UUID chosen, boolean atCounter) {
        UUID me = TenantContext.userId().orElse(null);
        Optional<SalePharmacist> found = pharmacists.findActive(tenantId).stream().filter(p -> p.worksAt(branchId))
                .filter(p -> chosen != null ? chosen.equals(p.getId()) : me != null && me.equals(p.getUserId())).findFirst();
        if (chosen != null && found.isEmpty() && atCounter) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_PHARMACIST_INVALID",
                    "Choose an active pharmacist who works at this branch.").setProperty("field", "pharmacistId");
        }
        return found.map(p -> new SalesInvoice.Dispenser(p.getId(), p.getName(), p.getRegNo(), p.getCouncilState())).orElse(null);
    }

    // ------------------------------------------------------------------ pricing

    private record Priced(List<PricedLine> lines, List<SalesServiceLine.Service> services, BigDecimal servicesTotal,
            PosMaths.Totals totals, String customerGstin, String placeOfSupply, boolean interState, Offers.Ask ask, Offers.Outcome offers,
            SellerTax seller) {
    }

    // ------------------------------------------------------------------ people and safety (POS-05, POS-30, CMP-13)

    /** The doctor on a bill without a prescription; with one, the prescription's own doctor counts. */
    private DoctorRef doctor(UUID tenantId, CounterBill bill) {
        if (bill.doctorId() == null || bill.prescriptionId() != null) {
            return null;
        }
        return facts.doctor(tenantId, bill.doctorId()).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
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
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_PATIENT_NAME_REQUIRED",
                    "Enter the patient's name: " + names + " goes in the schedule register.").setProperty("field", "customerName");
        }
        missed.add("No patient name for " + names);
    }

    /** Every warning found on the bill, all of them confirmed; a warning nobody confirmed refuses the bill. */
    private List<Warning> confirmedWarnings(UUID tenantId, CounterBill bill, List<UUID> billed, boolean atCounter, List<String> missed) {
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
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "SALES_POS_SAFETY_PHARMACIST_NEEDED",
                    "A pharmacist must confirm a safety warning on this bill. Hold the bill for them.");
        }
        if (!open.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_SAFETY_UNCONFIRMED",
                    "Confirm the safety warning first: " + open.getFirst().message())
                    .setProperty("warnings", open.stream().map(Warning::key).toList());
        }
        return found;
    }

    private Priced price(UUID tenantId, UUID branchId, CounterBill bill, UUID approvalKey, LocalDateTime moment, boolean checkLimits) {
        if (bill.lines().isEmpty() && bill.services().isEmpty()) {
            throw bad("SALES_POS_LINES_REQUIRED", "lines", "Add at least one medicine or service to the bill.");
        }
        if (bill.lines().size() + bill.services().size() > MAX_LINES) {
            throw bad("SALES_POS_TOO_MANY_LINES", "lines", "A bill can have at most " + MAX_LINES + " lines.");
        }
        BigDecimal billPct = percent(bill.billDiscountPct(), "billDiscountPct");
        List<UUID> itemIds = bill.lines().stream().map(CounterBill.Line::itemId).distinct().toList();
        Map<UUID, Item> found = items.find(tenantId, itemIds).stream()
                .collect(Collectors.toMap(Item::id, Function.identity()));
        Map<UUID, List<Batch>> byItem = stock.sellable(tenantId, branchId, itemIds, lastBlockedDate()).stream()
                .collect(Collectors.groupingBy(Batch::itemId));
        PriceMode mode = settings.flag("pricing.mrp_inclusive") ? PriceMode.MRP_INCLUSIVE : PriceMode.EXCLUSIVE;
        boolean looseAllowed = settings.flag("pricing.loose_sale");
        LocalDate today = today();
        // GST-01: over the counter the supply is where the shop is, unless the business bills by the customer's state.
        String shopState = saleBranches.findByTenantIdAndId(tenantId, branchId).map(SaleBranch::getStateCode).orElse(null);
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
            CounterBill.Line l = bill.lines().get(i);
            String at = "lines[" + i + "].";
            Item item = found.get(l.itemId());
            if (item == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_ITEM_NOT_FOUND",
                        "This medicine doesn't exist or is not active.").setProperty("field", at + "itemId");
            }
            List<Batch> batches = byItem.getOrDefault(l.itemId(), List.of());
            Batch batch = batches.stream().filter(b -> b.id().equals(l.batchId())).findFirst()
                    .orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION,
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
                    throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_DISCOUNT_ABOVE_LIMIT",
                            "The discount on " + item.name() + " is above your limit of " + SalesText.plain(max) + "%.")
                            .setProperty("field", at + "discountPct");
                }
            }
            TaxRateDirectory.Rate rate = item.hsnCode() == null ? null
                    : taxRates.forHsn(item.hsnCode(), today).orElse(null);
            if (rate == null) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_TAX_RATE_MISSING",
                        "There is no GST rate for " + item.name() + ". Set its HSN code and rate first.")
                        .setProperty("field", at + "itemId");
            }
            PosMaths.Line asked = new PosMaths.Line(packRate(batch), batch.mrp(), item.unitsPerPack(), qty, loose, pct, billPct, seller.rate(rate.rate()), seller.rate(rate.cess()));
            PosMaths.Priced p = PosMaths.price(asked, mode, intraState);
            if (p.aboveMrp()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_ABOVE_MRP",
                        item.name() + " would be billed above its MRP.").setProperty("field", at + "batchId");
            }
            if (reservedBlocksSale) {
                // INV-17: only what is not reserved can be sold (on hand of the sellable batches less the claims on the medicine at this branch).
                BigDecimal sold = soldOfItem.merge(item.id(), p.stockPacks(), BigDecimal::add);
                BigDecimal onHand = batches.stream().map(Batch::onHandQty).reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal available = onHand.subtract(reservations.reservedQty(tenantId, branchId, item.id()));
                if (sold.subtract(available).compareTo(ROUNDING_SLACK) > 0) {
                    throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_POS_STOCK_RESERVED", item.name() + ": only " + SalesText.plain(available.max(BigDecimal.ZERO)) + " is available, the rest is reserved for an order or a held bill.")
                            .setProperty("field", at + "qty");
                }
            }
            BigDecimal soFar = taken.merge(batch.id(), p.stockPacks(), BigDecimal::add);
            if (soFar.subtract(batch.onHandQty()).compareTo(ROUNDING_SLACK) > 0) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "Batch " + batch.batchNo() + " has only " + SalesText.plain(batch.onHandQty()) + " left.")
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
        List<SalesServiceLine.Service> services = services(tenantId, bill.services(), mode, intraState, seller, priced);
        BigDecimal servicesTotal = services.stream().map(SalesServiceLine.Service::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Priced(out, services, servicesTotal, PosMaths.totals(priced, settings.flag("pricing.round_grand_total")),
                buyer == null ? null : buyer.gstin(), place, !intraState, ask, offered, seller);
    }

    /** A composition dealer may not supply another state (CGST Act s.10, RESEARCHED_ANSWERS R-14). */
    static MarunthagamException compositionInterState() {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_COMPOSITION_INTER_STATE",
                "This company is under the composition scheme, so it can't sell to a customer in another state.")
                .setProperty("field", "partyId");
    }

    /** What the offers look at: every line, with a prescription medicine's worth nothing unless the business lets offers count for them. */
    private Offers.Ask offerAsk(UUID tenantId, UUID branchId, CounterBill bill, List<PricedLine> lines, LocalDateTime moment, boolean checkLimits) {
        Set<UUID> left = !bill.withOffers() || lines.isEmpty() || settings.flag("pricing.offers_on_prescription_items") ? Set.of()
                : facts.needPrescription(lines.stream().map(l -> l.item().id()).distinct().toList());
        List<Offers.Line> asked = lines.stream().map(l -> {
            PosMaths.Priced p = l.priced();
            boolean out = left.contains(l.item().id());
            return new Offers.Line(l.item().id(), p.stockPacks(), l.looseQty() == null && !out, out ? BigDecimal.ZERO : p.gross().subtract(p.itemDiscount()),
                    l.batch().expiryDate(), out || l.discountPct().signum() > 0);
        }).toList();
        return new Offers.Ask(tenantId, branchId, bill.partyId(), moment, bill.couponCode(), asked, from -> invoices.sumSpentSince(tenantId, bill.partyId(), from), checkLimits);
    }

    /** POS-26: the price and GST come from the service, and the bill discount is for medicines only. Adds to {@code priced}. */
    private List<SalesServiceLine.Service> services(UUID tenantId, List<CounterBill.Service> wanted, PriceMode mode, boolean intraState,
            SellerTax seller, List<PosMaths.Priced> priced) {
        Map<UUID, ServiceItem> found = serviceItems.findByTenantIdAndActiveTrueAndIdIn(tenantId, wanted.stream().map(CounterBill.Service::serviceId).distinct().toList())
                .stream().collect(Collectors.toMap(ServiceItem::getId, Function.identity()));
        List<SalesServiceLine.Service> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            ServiceItem row = found.get(wanted.get(i).serviceId());
            if (row == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_SERVICE_NOT_FOUND",
                        "This service doesn't exist or is switched off.").setProperty("field", "services[" + i + "].serviceId");
            }
            BigDecimal qty = quantity(wanted.get(i).qty(), "services[" + i + "].qty");
            PosMaths.Priced p = PosMaths.price(new PosMaths.Line(row.getRate(), row.getRate(), null, qty, null, BigDecimal.ZERO, BigDecimal.ZERO,
                    seller.rate(row.getGstRate()), BigDecimal.ZERO), mode, intraState);
            priced.add(p);
            out.add(new SalesServiceLine.Service(row.getId(), row.getName(), row.getSacCode(), qty, row.getRate(), seller.rate(row.getGstRate()), row.isGstExempt(), p.taxable(),
                    p.cgst(), p.sgst(), p.igst(), p.total()));
        }
        return out;
    }

    /** POS-23: the medicine the customer first asked for; it must have the same salts, strength and form. */
    private Item convertedFrom(UUID tenantId, CounterBill.Line line, String at) {
        if (line.convertedFromItemId() == null) {
            return null;
        }
        permissions.require(CONVERT);
        Item from = items.find(tenantId, List.of(line.convertedFromItemId())).stream().findFirst().orElse(null);
        // Read from the billed medicine: "same as" works both ways, and only medicines of this business are in the list.
        if (from == null || !items.sameMedicine(tenantId, line.itemId(), from.id())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_CONVERSION_INVALID",
                    "These two medicines don't have the same salts, strength and form.").setProperty("field", at + "convertedFromItemId");
        }
        if (!settings.flag("pricing.convert_prescription_items") && !facts.needPrescription(List.of(from.id(), line.itemId())).isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_CONVERSION_PRESCRIPTION",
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
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_FEFO_REASON_REQUIRED",
                    "An earlier-expiry batch of " + item.name() + " is in stock. Say why you are passing it over.")
                    .setProperty("field", at + "fefoReason");
        }
        permissions.require(FEFO_OVERRIDE);
        return text;
    }

    // ------------------------------------------------------------------ payments (POS-07)

    private record VoucherPart(String code, BigDecimal amount, String field) {
    }

    private record Money(List<SalesPayment.Taken> payments, List<VoucherPart> vouchers, BigDecimal tendered, BigDecimal change,
            BigDecimal credit, String label) {
    }

    /** A machine since switched off is still taken: the money went through it, perhaps on a bill kept while offline. */
    private UUID terminal(UUID tenantId, UUID branchId, CounterBill.Payment p, String at) {
        if (p.terminalId() == null) {
            return null;
        }
        if (!"CARD".equals(p.tender()) || !terminals.existsByTenantIdAndIdAndBranchId(tenantId, p.terminalId(), branchId)) {
            throw bad("SALES_POS_TERMINAL_INVALID", at + "terminalId", "Choose a card machine of this branch.");
        }
        return p.terminalId();
    }

    private Money money(UUID tenantId, UUID branchId, List<CounterBill.Payment> wanted, BigDecimal total, CustomerRef customer) {
        List<CounterBill.Payment> list = wanted == null ? List.of() : wanted;
        Map<String, String> labels = lookups.options("pos_tender").stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
        BigDecimal cash = BigDecimal.ZERO;
        BigDecimal other = BigDecimal.ZERO;
        BigDecimal onCredit = BigDecimal.ZERO;
        List<SalesPayment.Taken> out = new ArrayList<>();
        List<VoucherPart> vouchers = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            CounterBill.Payment p = list.get(i);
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
                out.add(new SalesPayment.Taken(p.tender(), value, GiftVoucherRules.masked(code), null));
                continue;
            }
            out.add(new SalesPayment.Taken(p.tender(), value, HeldBillRules.text(p.reference(), 40,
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
            out.add(0, new SalesPayment.Taken("CASH", kept, null, null));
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
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_BRANCH_NOT_FOUND",
                        "Choose one of the branches you work at.").setProperty("field", "branchId"));
    }

    private static final CounterBill.WalkIn NO_DETAILS = new CounterBill.WalkIn(null, null, null, null, false);

    /** POS-30: trimmed and checked; blanks become null. A saved customer's details stay on their record, not the bill. */
    private CounterBill.WalkIn walkIn(CounterBill.WalkIn wanted, CustomerRef customer) {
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
        return new CounterBill.WalkIn(mobile, wanted.age(), gender, address, wanted.consent());
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    private CustomerRef customer(UUID tenantId, UUID partyId) {
        if (partyId == null) {
            return null;
        }
        CustomerRef c = customers.find(tenantId, partyId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "SALES_POS_CUSTOMER_NOT_FOUND", "This customer doesn't exist.").setProperty("field", "partyId"));
        if (!c.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_POS_CUSTOMER_INACTIVE",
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
        return new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
    }

    private static String cut(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    private static Map<String, Object> snapshot(String docNo, PosMaths.Totals t, List<PricedLine> lines,
            Money money, List<SalesServiceLine.Service> services, List<Warning> warnings, List<String> missed,
            List<Offers.Applied> offers) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", docNo);
        m.put("grandTotal", SalesText.amount(t.grandTotal()));
        m.put("paidBy", money.label());
        m.put("lines", lines.stream().map(l -> {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("item", l.item().name());
            line.put("batch", l.batch().batchNo());
            line.put("qty", SalesText.plain(l.priced().stockPacks()));
            if (l.fefoReason() != null) {
                line.put("fefoOverride", l.fefoReason());
            }
            if (l.convertedFrom() != null) {
                line.put("convertedFrom", l.convertedFrom().name());
            }
            return line;
        }).toList());
        if (!offers.isEmpty()) {
            m.put("offers", offers.stream().map(o -> o.name() + (o.couponCode() == null ? "" : " (" + o.couponCode() + ")") + ": " + SalesText.amount(o.discount())).toList());
        }
        if (!services.isEmpty()) {
            m.put("services", services.stream().map(s -> s.name() + " x " + SalesText.plain(s.qty())).toList());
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
