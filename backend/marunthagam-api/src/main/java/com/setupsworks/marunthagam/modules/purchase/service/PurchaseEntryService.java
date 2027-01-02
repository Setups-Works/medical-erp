package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
import com.setupsworks.marunthagam.modules.inventory.api.StockReceipts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchasePosted;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseReversed;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseTax;
import com.setupsworks.marunthagam.modules.purchase.domain.LandedCost;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseLine.Content;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseLine;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContract;
import com.setupsworks.marunthagam.modules.purchase.domain.RateContractRules;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseEntryLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseEntryRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseReverseRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseEntryDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseEntryMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository.EntryFacts;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository.TaxFacts;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Entering a purchase invoice (PUR-02, PRC-01), posting it into stock (PUR-07) and reversing it (PUR-08). The GST
 * rate comes from the medicine's HSN on the supplier's invoice date; a supplier who may not collect GST carries none;
 * the same state as the branch means CGST + SGST, else IGST. A posted invoice is never edited.
 *
 * <p>Builder's choices, Prakalya to confirm: scheme % is taken before trade discount unless the tenant's pricing.discount_order is TRADE_FIRST (PRC-05, R-05);
 * free packs go into stock and share the cost; landed cost = (taxable + the line's share of freight and other charges)
 * / (billed + free) per base unit (PUR-06: shares by taxable value; the charges are billed without GST and added to
 * the total); input tax is assumed claimable, so it is not part of the cost; a batch expiring before today is refused;
 * the books (accounting vouchers) are written by the accounting listener from PurchasePosted / PurchaseReversed.
 */
@Service
public class PurchaseEntryService {


    static final String DOC_TYPE = "PUR";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");
    private static final Pattern CHARGE = Pattern.compile("^\\d{1,9}(\\.\\d{1,2})?$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern MONTH_YEAR = Pattern.compile("^(\\d{1,2})/(\\d{4})$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PurchaseInvoiceRepository invoices;
    private final PurchaseLineRepository lineRows;
    private final PurchaseItemRepository itemRows;
    private final PurchaseSupplierRepository supplierRows;
    private final PurchaseBranchRepository branchRows;
    private final RateContractRepository contracts;
    private final PurchaseEntryMapper mapper;
    private final PurchaseOrderService orders;
    private final PurchaseOrderProperties limits;
    private final PurchaseTax tax;
    private final TaxRateDirectory taxRates;
    private final UnitConversions conversions;
    private final StockReceipts stock;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    private final InputTaxCredit inputCredit;
    PurchaseEntryService(PurchaseInvoiceRepository invoices, PurchaseLineRepository lineRows,
            PurchaseItemRepository itemRows, PurchaseSupplierRepository supplierRows,
            PurchaseBranchRepository branchRows, RateContractRepository contracts, PurchaseEntryMapper mapper,
            PurchaseOrderService orders, PurchaseOrderProperties limits,
            PurchaseTax tax, TaxRateDirectory taxRates, UnitConversions conversions, StockReceipts stock,
            FinancialYearLookup years, NumberSeriesFacade numbers, SettingsFacade settings,
            AuditRecorder audit, Clock clock, ApplicationEventPublisher events, InputTaxCredit inputCredit) {
        this.inputCredit = inputCredit;
        this.invoices = invoices;
        this.lineRows = lineRows;
        this.itemRows = itemRows;
        this.supplierRows = supplierRows;
        this.branchRows = branchRows;
        this.mapper = mapper;
        this.contracts = contracts;
        this.orders = orders;
        this.limits = limits;
        this.tax = tax;
        this.taxRates = taxRates;
        this.conversions = conversions;
        this.stock = stock;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    public record PurchaseSaved(PurchaseEntryDetailResponse invoice, boolean replayed) {
    }

    @Transactional(readOnly = true)
    public PurchaseEntryDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, invoices.findByTenantIdAndId(tenantId, id).orElseThrow(PurchaseEntryService::notFound));
    }

    /** Saves a draft. The same Idempotency-Key from the same person returns the first one. */
    @Transactional
    public PurchaseSaved create(PurchaseEntryRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            invoices.lock("purchase_invoice:" + tenantId + ":" + idempotencyKey);
            var earlier = invoices.findByTenantIdAndCreatedByAndIdempotencyKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) {
                return new PurchaseSaved(detail(tenantId, earlier.get()), true);
            }
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID branchId = branch(tenantId, in.branchId());
        var supplier = supplierRows.findTaxFacts(tenantId, in.supplierId()).filter(TaxFacts::getActive).orElseThrow(
                () -> bad("PURCHASE_SUPPLIER_INVALID", "Choose one of your active suppliers.", "supplierId"));
        String number = in.supplierInvoiceNo() == null ? "" : in.supplierInvoiceNo().trim();
        if (number.isEmpty() || number.length() > 40 || CONTROL.matcher(number).find()) {
            throw bad("PURCHASE_SUPPLIER_INVOICE_NO_INVALID", "Enter the supplier's invoice number (up to 40).",
                    "supplierInvoiceNo");
        }
        LocalDate date = in.supplierInvoiceDate();
        if (date == null || date.isAfter(today)) {
            throw bad("PURCHASE_SUPPLIER_INVOICE_DATE_INVALID", "Enter the invoice date, today or earlier.",
                    "supplierInvoiceDate");
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        if (notes != null && notes.length() > 500) {
            throw bad("PURCHASE_NOTES_TOO_LONG", "Keep the notes under 500 characters.", "notes");
        }
        BigDecimal freight = charge(in.freight(), "freight");
        BigDecimal other = charge(in.otherCharges(), "otherCharges");
        List<Content> lines = check(tenantId, supplier.getId(), in.lines(), date, today, supplier.getChargesTax());

        var fy = years.forBranchOn(branchId, today).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "PURCHASE_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books."));
        invoices.lock("purchase_invoice:" + tenantId + ":" + supplier.getId() + ":" + fy.id() + ":"
                + number.toLowerCase(Locale.ROOT));
        if (invoices.supplierNumberUsed(tenantId, supplier.getId(), fy.id(), number)) {
            throw duplicate();
        }
        boolean intraState = true;
        if (supplier.getChargesTax()) {
            String supplierState = supplier.getGstin() != null ? supplier.getGstin().substring(0, 2) : supplier.getStateCode();
            if (supplierState == null || supplierState.isBlank()) {
                throw bad("PURCHASE_SUPPLIER_STATE_MISSING", "Set the supplier's state or GSTIN first.", "supplierId");
            }
            intraState = supplierState.equals(branchRows.findStateCode(tenantId, branchId));
        }
        var amounts = tax.compute(lines.stream().map(l -> new PurchaseTax.Line(l.prices().rate(), l.qty(),
                l.discounts().scheme(), l.discounts().trade(), l.gstRate(), l.discounts().cash(),
                l.discounts().special())).toList(), intraState, settings.flag("pricing.round_grand_total"),
                "TRADE_FIRST".equals(settings.option("pricing.discount_order")));

        UUID id = Uuids.v7();
        String docNo = numbers.next(branchId, DOC_TYPE, fy.id(), null).number();
        List<PurchaseLine> rows = new ArrayList<>();
        BigDecimal discountTotal = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            Content l = lines.get(i);
            var a = amounts.lines().get(i);
            // Everything taken off the gross: scheme, trade, cash and special discount.
            discountTotal = discountTotal.add(l.prices().rate().multiply(l.qty()).setScale(4, RoundingMode.HALF_UP).subtract(a.taxable()));
            rows.add(new PurchaseLine(tenantId, id, i + 1, l, new PurchaseLine.Amounts(a.taxable(), a.cgst(), a.sgst(),
                    a.igst(), a.total()), userId, clock.instant()));
        }
        var invoice = invoices.saveAndFlush(new PurchaseInvoice(id, tenantId,
                branchRows.findByTenantIdAndId(tenantId, branchId).orElseThrow(),
                supplierRows.findByTenantIdAndId(tenantId, supplier.getId()).orElseThrow(),
                new PurchaseInvoice.Numbers(fy.id(), docNo, today, number, date), notes,
                new PurchaseInvoice.Amounts(amounts.taxable(), amounts.cgst(), amounts.sgst(), amounts.igst(),
                        discountTotal, freight, other, amounts.roundOff(), amounts.grandTotal().add(freight).add(other)),
                idempotencyKey, userId, clock.instant()));
        lineRows.saveAllAndFlush(rows);
        PurchaseEntryDetailResponse saved = detail(tenantId, invoice);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_INVOICE, id,
                "Entered purchase invoice " + docNo + " from " + supplier.getName()).after(snapshot(saved)));
        return new PurchaseSaved(saved, false);
    }

    /** DRAFT to POSTED: every line goes into its batch. */
    @Transactional
    public PurchaseEntryDetailResponse post(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        PurchaseInvoice h = lock(tenantId, id, version, "DRAFT", "Only a draft invoice can be posted.");
        orders.usableBranches(tenantId).stream().filter(b -> b.id().equals(h.getBranch().getId())).findFirst()
                .orElseThrow(() -> bad("PURCHASE_BRANCH_INVALID", "You don't work at this invoice's branch.", null));
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        List<PurchaseLine> lines = lineRows.findByTenantIdAndInvoiceIdOrderByLineNo(tenantId, id);
        var items = facts(tenantId, lines.stream().map(l -> l.getItem().getId()).toList());
        List<StockReceipts.ReceiptLine> receipt = new ArrayList<>();
        List<BigDecimal> unitsOf = new ArrayList<>();
        for (var l : lines) {
            if (l.getExpiry().isBefore(today)) {
                throw bad("PURCHASE_BATCH_EXPIRED", "Batch " + l.getBatchNo() + " has expired.", null);
            }
            BigDecimal perPack = unitsPerPack(items.get(l.getItem().getId()));
            BigDecimal packs = l.getQty().add(l.getFreeQty());
            unitsOf.add(packs.multiply(perPack).setScale(4, RoundingMode.HALF_UP));
        }
        var shares = LandedCost.allocate(h.getFreight().add(h.getOtherCharges()), IntStream
                .range(0, lines.size()).mapToObj(i -> new LandedCost.Basis(lines.get(i).getTaxable(), unitsOf.get(i)))
                .toList());
        boolean credit = inputCredit.claims(tenantId, h.getBranch().getId());
        for (int i = 0; i < lines.size(); i++) {
            var l = lines.get(i);
            BigDecimal units = unitsOf.get(i);
            // Without input tax credit the supplier's GST is part of what the goods cost.
            BigDecimal tax = credit ? BigDecimal.ZERO : l.getCgst().add(l.getSgst()).add(l.getIgst());
            BigDecimal landed = l.getTaxable().add(tax).add(shares.get(i)).divide(units, 4, RoundingMode.HALF_UP);
            receipt.add(new StockReceipts.ReceiptLine(l.getId(), l.getItem().getId(), l.getBatchNo(), l.getExpiry(),
                    l.getMrp(), l.getPtr(), l.getPts(), l.getSellingRate(), l.getRate(), landed, units));
        }
        List<UUID> batches = stock.receive(tenantId, h.getBranch().getId(), id, receipt, userId);
        for (int i = 0; i < batches.size(); i++) {
            lines.get(i).receivedInto(batches.get(i));
        }
        h.post(credit, userId, clock.instant());
        invoices.flush();
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.PURCHASE_INVOICE, id,
                "Posted purchase invoice " + h.getDocNo() + " into stock"));
        // The books follow the stock in the same transaction (PUR-07); a listener that cannot post undoes the posting.
        events.publishEvent(new PurchasePosted(tenantId, h.getBranch().getId(), id, h.getDocNo(), h.getDocDate(), h.getSupplier().getId(),
                h.getTaxableTotal(), h.getCgstTotal(), h.getSgstTotal(), h.getIgstTotal(), h.getFreight().add(h.getOtherCharges()), h.getRoundOff(),
                h.getGrandTotal(), credit));
        return detail(tenantId, h);
    }

    /** POSTED to REVERSED with opposite stock movements; refused when the stock has been used. */
    @Transactional
    public PurchaseEntryDetailResponse reverse(UUID id, PurchaseReverseRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.length() < 3 || reason.length() > 200) {
            throw bad("PURCHASE_REVERSE_REASON_INVALID", "Say why (3 to 200 characters).", "reason");
        }
        PurchaseInvoice h = lock(tenantId, id, version, "POSTED", "Only a posted invoice can be reversed.");
        orders.usableBranches(tenantId).stream().filter(b -> b.id().equals(h.getBranch().getId())).findFirst()
                .orElseThrow(() -> bad("PURCHASE_BRANCH_INVALID", "You don't work at this invoice's branch.", null));
        stock.reverse(tenantId, h.getBranch().getId(), id, userId);
        h.reverse(reason, userId, clock.instant());
        invoices.flush();
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.PURCHASE_INVOICE, id,
                "Reversed purchase invoice " + h.getDocNo() + ": " + reason));
        events.publishEvent(new PurchaseReversed(tenantId, h.getBranch().getId(), id, h.getDocNo(),
                LocalDate.now(clock.withZone(BUSINESS_ZONE))));
        return detail(tenantId, h);
    }

    private PurchaseInvoice lock(UUID tenantId, UUID id, long version, String status, String wrongStatus) {
        PurchaseInvoice h = invoices.findForUpdate(tenantId, id).orElseThrow(PurchaseEntryService::notFound);
        if (h.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!status.equals(h.getStatus())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_STATUS_CONFLICT", wrongStatus);
        }
        return h;
    }

    private UUID branch(UUID tenantId, UUID wanted) {
        var usable = orders.usableBranches(tenantId);
        if (wanted == null && usable.size() == 1) {
            return usable.get(0).id();
        }
        return usable.stream().map(b -> b.id()).filter(id -> id.equals(wanted)).findFirst()
                .orElseThrow(() -> bad("PURCHASE_BRANCH_INVALID", "Choose one of the branches you work at.", "branchId"));
    }

    private Map<UUID, EntryFacts> facts(UUID tenantId, Collection<UUID> ids) {
        return ids.isEmpty() ? Map.of() : itemRows.findEntryFacts(tenantId, Set.copyOf(ids)).stream()
                .collect(Collectors.toMap(EntryFacts::getId, f -> f));
    }

    /** Base units in one pack: 1 unless the medicine has a loose unit with a conversion from its pack unit. */
    private BigDecimal unitsPerPack(EntryFacts item) {
        if (item.getPackUnitId() == null || item.getLooseUnitId() == null) {
            return BigDecimal.ONE;
        }
        return conversions.factor(item.getPackUnitId(), item.getLooseUnitId()).orElseThrow(() -> bad(
                "PURCHASE_UNIT_CONVERSION_MISSING",
                "Set how many loose units are in a pack of " + item.getName() + " under Unit conversion.", null));
    }

    private List<Content> check(UUID tenantId, UUID supplierId, List<PurchaseEntryLineRequest> in, LocalDate invoiceDate, LocalDate today,
            boolean chargesTax) {
        if (in == null || in.isEmpty() || in.size() > limits.maxLines()) {
            throw bad("PURCHASE_LINES_INVALID", "Add from 1 to " + limits.maxLines() + " lines.", "lines");
        }
        List<UUID> itemIds = in.stream().map(PurchaseEntryLineRequest::itemId).filter(Objects::nonNull).distinct().toList();
        var items = facts(tenantId, itemIds);
        Map<UUID, PurchaseItem> rows = itemRows.findByTenantIdAndIdIn(tenantId, itemIds).stream()
                .collect(Collectors.toMap(PurchaseItem::getId, r -> r));
        var schemes = schemes(tenantId, supplierId, items.keySet(), invoiceDate);
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            PurchaseEntryLineRequest l = in.get(i);
            String at = "Line " + (i + 1) + ": ";
            EntryFacts item = items.get(l.itemId());
            if (item == null || !item.getActive()) {
                throw line(at + "choose an active medicine.", i, "itemId");
            }
            String batch = l.batchNo() == null ? "" : l.batchNo().trim();
            if (batch.isEmpty() || batch.length() > 40 || CONTROL.matcher(batch).find()) {
                throw line(at + "enter the batch number.", i, "batchNo");
            }
            LocalDate expiry = expiry(l.expiry());
            if (expiry == null) {
                throw line(at + "enter the expiry as MM/YYYY.", i, "expiry");
            }
            if (expiry.isBefore(today)) {
                throw bad("PURCHASE_BATCH_EXPIRED", at + "this batch has already expired.", "lines[" + i + "].expiry");
            }
            BigDecimal qty = number(l.qty(), QTY, at + "enter a quantity above 0.", i, "qty", true);
            if (qty.signum() == 0) {
                throw line(at + "enter a quantity above 0.", i, "qty");
            }
            BigDecimal free = number(l.freeQty(), QTY, at + "check the free quantity.", i, "freeQty", false);
            var slab = schemes.get(l.itemId());
            if ((l.freeQty() == null || l.freeQty().isBlank()) && slab != null) {
                // Nothing typed: the scheme in force gives the free packs (whole slabs only, PRC-04).
                free = RateContractRules.freeFor(slab[0], slab[1], qty);
            }
            BigDecimal rate = number(l.rate(), MONEY, at + "enter the rate.", i, "rate", true);
            BigDecimal mrp = number(l.mrp(), MONEY, at + "enter the MRP.", i, "mrp", true);
            if (mrp.signum() == 0) {
                throw line(at + "enter the MRP.", i, "mrp");
            }
            BigDecimal ptr = optional(l.ptr(), at + "check the PTR.", i, "ptr");
            BigDecimal pts = optional(l.pts(), at + "check the PTS.", i, "pts");
            BigDecimal selling = optional(l.sellingRate(), at + "check the selling rate.", i, "sellingRate");
            if (selling != null && selling.compareTo(mrp) > 0) {
                throw line(at + "the selling rate can't be above the MRP.", i, "sellingRate");
            }
            BigDecimal scheme = percent(l.schemePct(), at + "check the scheme %.", i, "schemePct");
            BigDecimal discount = percent(l.discountPct(), at + "check the discount %.", i, "discountPct");
            BigDecimal cash = percent(l.cashDiscountPct(), at + "check the cash discount %.", i, "cashDiscountPct");
            BigDecimal special = percent(l.specialDiscountPct(), at + "check the special discount %.", i, "specialDiscountPct");
            out.add(new Content(rows.get(l.itemId()), batch, expiry, qty, free, new PurchaseLine.Prices(rate, mrp, ptr, pts,
                    selling), new PurchaseLine.Discounts(scheme, discount, cash, special),
                    chargesTax ? gstRate(item, invoiceDate, at, i) : BigDecimal.ZERO));
        }
        return out;
    }

    /** Freight and other charges: blank is nothing; otherwise rupees to 2 dp. */
    private static BigDecimal charge(String text, String field) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty()) {
            return BigDecimal.ZERO;
        }
        if (!CHARGE.matcher(s).matches()) {
            throw bad("PURCHASE_CHARGE_INVALID", "Enter the charge in rupees, up to 2 decimals.", field);
        }
        return new BigDecimal(s);
    }

    /** Free-quantity scheme per medicine on {@code on}: the supplier's contract first, else the tenant's scheme. */
    private Map<UUID, BigDecimal[]> schemes(UUID tenantId, UUID supplierId, Collection<UUID> itemIds,
            LocalDate on) {
        Map<UUID, BigDecimal[]> out = new HashMap<>();
        if (itemIds.isEmpty()) {
            return out;
        }
        itemRows.findFreeQtySchemes(tenantId, itemIds, on)
                .forEach(s -> out.put(s.getItemId(), new BigDecimal[] {s.getBuyQty(), s.getFreeQty()}));
        for (RateContract c : contracts.findValid(tenantId, supplierId, itemIds, on)) {
            if (c.getSchemeBuy() != null) {
                out.put(c.getItem().getId(), new BigDecimal[] {c.getSchemeBuy(), c.getSchemeFree()});
            }
        }
        return out;
    }

    private BigDecimal gstRate(EntryFacts item, LocalDate on, String at, int i) {
        var rate = (item.getHsn() == null ? Optional.<TaxRateDirectory.Rate>empty()
                : taxRates.forHsn(item.getHsn(), on))
                .or(() -> item.getTaxRateId() == null ? Optional.empty() : taxRates.rate(item.getTaxRateId()))
                .orElseThrow(() -> line(at + "set the HSN and GST of " + item.getName() + " first.", i, "itemId"));
        if (rate.cess() != null && rate.cess().signum() > 0) {
            throw line(at + "purchases with GST cess can't be entered yet.", i, "itemId");
        }
        return rate.rate();
    }

    private static BigDecimal number(String text, Pattern pattern, String message, int i, String field,
            boolean required) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty() && !required) {
            return BigDecimal.ZERO;
        }
        if (!pattern.matcher(s).matches()) {
            throw line(message, i, field);
        }
        return new BigDecimal(s);
    }

    private static BigDecimal optional(String text, String message, int i, String field) {
        return text == null || text.isBlank() ? null : number(text, MONEY, message, i, field, true);
    }

    private static BigDecimal percent(String text, String message, int i, String field) {
        BigDecimal v = number(text, PERCENT, message, i, field, false);
        if (v.compareTo(HUNDRED) > 0) {
            throw line(message, i, field);
        }
        return v;
    }

    /** The last day of the month printed on the pack (CALCULATIONS.md section 18); null when not MM/YYYY. */
    static LocalDate expiry(String text) {
        Matcher m = MONTH_YEAR.matcher(text == null ? "" : text.trim());
        try {
            return m.matches() ? YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))).atEndOfMonth()
                    : null;
        } catch (DateTimeException e) {
            return null;
        }
    }

    private PurchaseEntryDetailResponse detail(UUID tenantId, PurchaseInvoice h) {
        List<PurchaseLine> lines = lineRows.findByTenantIdAndInvoiceIdOrderByLineNo(tenantId, h.getId());
        UUID supplierId = h.getSupplier().getId();
        String warning = supplierRows.findGstStatus(tenantId, supplierId).filter(g -> !"ACTIVE".equals(g.getStatus()))
                .map(g -> "The GST portal showed this supplier's GSTIN as " + g.getStatus().toLowerCase(Locale.ROOT)
                        + " when it was checked on " + g.getCheckedOn() + ". Input tax on this bill may not be claimable.")
                .orElse(null);
        return mapper.toDetail(h, lines, deviations(tenantId, h, lines), invoices.findLookAlikes(tenantId, supplierId,
                h.getId(), h.getSupplierInvoiceNo(), h.getSupplierInvoiceDate(), h.getGrandTotal()), warning);
    }

    /** Lines that break the supplier's rate contract on the invoice date (PTY-14): flagged, never blocked. */
    private List<RateContractRules.Deviation> deviations(UUID tenantId, PurchaseInvoice h, List<PurchaseLine> lines) {
        Map<UUID, RateContract> valid = contracts.findValid(tenantId, h.getSupplier().getId(),
                lines.stream().map(l -> l.getItem().getId()).distinct().toList(), h.getSupplierInvoiceDate()).stream()
                .collect(Collectors.toMap(c -> c.getItem().getId(), c -> c, (newest, older) -> newest));
        List<RateContractRules.Deviation> out = new ArrayList<>();
        for (PurchaseLine l : lines) {
            RateContract c = valid.get(l.getItem().getId());
            if (c != null) {
                out.addAll(RateContractRules.check(l.getLineNo(), new RateContractRules.Terms(c.getAgreedRate(),
                        c.getDiscountPct(), c.getSchemeBuy(), c.getSchemeFree()), l.getRate(), l.getDiscountPct(),
                        l.getQty(), l.getFreeQty()));
            }
        }
        return out;
    }

    private static Map<String, Object> snapshot(PurchaseEntryDetailResponse d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", d.docNo());
        m.put("supplierInvoiceNo", d.supplierInvoiceNo());
        m.put("lines", d.lines().size());
        m.put("grandTotal", d.grandTotal());
        return m;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_INVOICE_NOT_FOUND",
                "This purchase invoice doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_DUPLICATE_SUPPLIER_INVOICE",
                "This supplier invoice number has already been entered this year.");
    }

    private static MarunthagamException line(String message, int index, String field) {
        return bad("PURCHASE_LINE_INVALID", message, "lines[" + index + "]." + field);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(ErrorKind.INVALID, code, message);
        return field == null ? e : e.setProperty("field", field);
    }
}
