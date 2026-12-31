package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.setupsworks.marunthagam.modules.purchase.domain.RateContractRules;
import com.setupsworks.marunthagam.modules.purchase.repository.RateContractStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseEntryStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseEntryStore.Header;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseEntryStore.ItemFacts;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "purchase.invoice.view";
    public static final String CREATE = "purchase.invoice.create";
    public static final String POST = "purchase.invoice.post";
    public static final String REVERSE = "purchase.invoice.reverse";

    static final String DOC_TYPE = "PUR";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");
    private static final Pattern CHARGE = Pattern.compile("^\\d{1,9}(\\.\\d{1,2})?$");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern MONTH_YEAR = Pattern.compile("^(\\d{1,2})/(\\d{4})$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final PurchaseEntryStore store;
    private final RateContractStore contracts;
    private final PurchaseOrderService orders;
    private final PurchaseOrderProperties limits;
    private final PurchaseTax tax;
    private final TaxRateDirectory taxRates;
    private final UnitConversions conversions;
    private final StockReceipts stock;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    private final com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit inputCredit;
    PurchaseEntryService(PurchaseEntryStore store, RateContractStore contracts, PurchaseOrderService orders, PurchaseOrderProperties limits,
            PurchaseTax tax, TaxRateDirectory taxRates, UnitConversions conversions, StockReceipts stock,
            FinancialYearLookup years, NumberSeriesFacade numbers, SettingsFacade settings,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, ApplicationEventPublisher events, com.setupsworks.marunthagam.modules.tenancy.api.InputTaxCredit inputCredit) {
        this.inputCredit = inputCredit;
        this.store = store;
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
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    /** One line as typed: money and quantities are decimal text, expiry is MM/YYYY. Prices are per pack. */
    public record PurchaseLineInput(UUID itemId, String batchNo, String expiry, String qty, String freeQty,
            String rate, String mrp, String ptr, String pts, String sellingRate, String schemePct,
            String discountPct, String cashDiscountPct, String specialDiscountPct) {

        /** A line without cash or special discount (inbox drafts). */
        public PurchaseLineInput(UUID itemId, String batchNo, String expiry, String qty, String freeQty, String rate,
                String mrp, String ptr, String pts, String sellingRate, String schemePct, String discountPct) {
            this(itemId, batchNo, expiry, qty, freeQty, rate, mrp, ptr, pts, sellingRate, schemePct, discountPct, null, null);
        }
    }

    public record PurchaseEntry(UUID supplierId, UUID branchId, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String notes, String freight, String otherCharges,
            List<PurchaseLineInput> lines) {
    }

    public record PurchaseEntryLine(int lineNo, UUID itemId, String itemCode, String itemName, String batchNo,
            String expiry, String qty, String freeQty, String rate, String mrp, String ptr, String pts,
            String sellingRate, String schemePct, String discountPct, String cashDiscountPct, String specialDiscountPct,
            String gstRate, String taxable, String cgst,
            String sgst, String igst, String total) {
    }

    public record PurchaseEntryDetail(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String supplierInvoiceNo, LocalDate supplierInvoiceDate,
            String status, String notes, String taxable, String cgst, String sgst, String igst, String discount,
            String freight, String otherCharges, String roundOff, String grandTotal, Instant postedAt, Instant reversedAt, String reverseReason,
            long version, List<PurchaseEntryLine> lines, List<RateContractRules.Deviation> deviations,
            List<String> possibleDuplicates, String supplierGstWarning) {
    }

    public record PurchaseSaved(PurchaseEntryDetail invoice, boolean replayed) {
    }

    private record Checked(ItemFacts item, String batchNo, LocalDate expiry, BigDecimal qty, BigDecimal free,
            BigDecimal rate, BigDecimal mrp, BigDecimal ptr, BigDecimal pts, BigDecimal selling, BigDecimal scheme,
            BigDecimal discount, BigDecimal cashDiscount, BigDecimal specialDiscount, BigDecimal gstRate) {
    }

    @Transactional(readOnly = true)
    public PurchaseEntryDetail get(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), id);
    }

    /** Saves a draft. The same Idempotency-Key from the same person returns the first one. */
    @Transactional
    public PurchaseSaved create(PurchaseEntry in, UUID idempotencyKey) {
        return create(in, idempotencyKey, true);
    }

    /** {@code checkPermission} false only for a bill the inbox drafts itself (PUR-21): no one is signed in. */
    PurchaseSaved create(PurchaseEntry in, UUID idempotencyKey, boolean checkPermission) {
        if (checkPermission) {
            permissions.require(CREATE);
        }
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            var earlier = store.findByKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) {
                return new PurchaseSaved(detail(tenantId, earlier.get()), true);
            }
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID branchId = branch(tenantId, in.branchId());
        var supplier = store.supplier(tenantId, in.supplierId()).filter(s -> s.active()).orElseThrow(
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
        List<Checked> lines = check(tenantId, supplier.id(), in.lines(), date, today, supplier.chargesTax());

        var fy = years.forBranchOn(branchId, today).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books."));
        if (store.supplierNumberUsed(tenantId, supplier.id(), fy.id(), number)) {
            throw duplicate();
        }
        boolean intraState = true;
        if (supplier.chargesTax()) {
            String supplierState = supplier.gstin() != null ? supplier.gstin().substring(0, 2) : supplier.stateCode();
            if (supplierState == null || supplierState.isBlank()) {
                throw bad("PURCHASE_SUPPLIER_STATE_MISSING", "Set the supplier's state or GSTIN first.", "supplierId");
            }
            intraState = supplierState.equals(store.branchState(tenantId, branchId));
        }
        var amounts = tax.compute(lines.stream().map(l -> new PurchaseTax.Line(l.rate(), l.qty(), l.scheme(),
                l.discount(), l.gstRate(), l.cashDiscount(), l.specialDiscount())).toList(), intraState, settings.flag("pricing.round_grand_total"),
                "TRADE_FIRST".equals(settings.option("pricing.discount_order")));

        UUID id = Uuids.v7();
        String docNo = numbers.next(branchId, DOC_TYPE, fy.id(), null).number();
        List<PurchaseEntryStore.Line> rows = new ArrayList<>();
        BigDecimal discountTotal = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            Checked l = lines.get(i);
            var a = amounts.lines().get(i);
            // Everything taken off the gross: scheme, trade, cash and special discount.
            discountTotal = discountTotal.add(l.rate().multiply(l.qty()).setScale(4, RoundingMode.HALF_UP).subtract(a.taxable()));
            rows.add(new PurchaseEntryStore.Line(Uuids.v7(), i + 1, l.item().id(), l.item().code(), l.item().name(),
                    l.batchNo(), l.expiry(), l.qty(), l.free(), l.rate(), l.mrp(), l.ptr(), l.pts(), l.selling(),
                    l.scheme(), l.discount(), l.cashDiscount(), l.specialDiscount(), l.gstRate(), a.taxable(), a.cgst(), a.sgst(), a.igst(), a.total()));
        }
        Header header = new Header(id, branchId, null, fy.id(), docNo, today, supplier.id(), supplier.name(), number,
                date, "DRAFT", notes, amounts.taxable(), amounts.cgst(), amounts.sgst(), amounts.igst(),
                discountTotal, freight, other, amounts.roundOff(), amounts.grandTotal().add(freight).add(other), null, null,
                null, 0);
        try {
            store.insert(tenantId, header, rows, idempotencyKey, userId, clock.instant());
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
        PurchaseEntryDetail saved = detail(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_INVOICE, id,
                "Entered purchase invoice " + docNo + " from " + supplier.name()).after(snapshot(saved)));
        return new PurchaseSaved(saved, false);
    }

    /** DRAFT to POSTED: every line goes into its batch. */
    @Transactional
    public PurchaseEntryDetail post(UUID id, long version) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = lock(tenantId, id, version, "DRAFT", "Only a draft invoice can be posted.");
        orders.usableBranches(tenantId).stream().filter(b -> b.id().equals(h.branchId())).findFirst()
                .orElseThrow(() -> bad("PURCHASE_BRANCH_INVALID", "You don't work at this invoice's branch.", null));
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        List<PurchaseEntryStore.Line> lines = store.lines(tenantId, id);
        var items = store.items(tenantId, lines.stream().map(PurchaseEntryStore.Line::itemId).distinct().toList());
        List<StockReceipts.ReceiptLine> receipt = new ArrayList<>();
        List<BigDecimal> unitsOf = new ArrayList<>();
        for (var l : lines) {
            if (l.expiry().isBefore(today)) {
                throw bad("PURCHASE_BATCH_EXPIRED", "Batch " + l.batchNo() + " has expired.", null);
            }
            BigDecimal perPack = unitsPerPack(items.get(l.itemId()));
            BigDecimal packs = l.qty().add(l.freeQty());
            unitsOf.add(packs.multiply(perPack).setScale(4, RoundingMode.HALF_UP));
        }
        var shares = LandedCost.allocate(h.freight().add(h.otherCharges()), java.util.stream.IntStream
                .range(0, lines.size()).mapToObj(i -> new LandedCost.Basis(lines.get(i).taxable(), unitsOf.get(i)))
                .toList());
        boolean credit = inputCredit.claims(tenantId, h.branchId());
        for (int i = 0; i < lines.size(); i++) {
            var l = lines.get(i);
            BigDecimal units = unitsOf.get(i);
            // Without input tax credit the supplier's GST is part of what the goods cost.
            BigDecimal tax = credit ? BigDecimal.ZERO : l.cgst().add(l.sgst()).add(l.igst());
            BigDecimal landed = l.taxable().add(tax).add(shares.get(i)).divide(units, 4, RoundingMode.HALF_UP);
            receipt.add(new StockReceipts.ReceiptLine(l.id(), l.itemId(), l.batchNo(), l.expiry(), l.mrp(), l.ptr(),
                    l.pts(), l.sellingRate(), l.rate(), landed, units));
        }
        List<UUID> batches = stock.receive(tenantId, h.branchId(), id, receipt, userId);
        for (int i = 0; i < batches.size(); i++) {
            store.setBatch(tenantId, receipt.get(i).lineId(), batches.get(i));
        }
        store.markPosted(tenantId, id, credit, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.APPROVE, AuditEntity.PURCHASE_INVOICE, id,
                "Posted purchase invoice " + h.docNo() + " into stock"));
        // The books follow the stock in the same transaction (PUR-07); a listener that cannot post undoes the posting.
        events.publishEvent(new PurchasePosted(tenantId, h.branchId(), id, h.docNo(), h.docDate(), h.supplierId(),
                h.taxable(), h.cgst(), h.sgst(), h.igst(), h.freight().add(h.otherCharges()), h.roundOff(),
                h.grandTotal(), credit));
        return detail(tenantId, id);
    }

    /** POSTED to REVERSED with opposite stock movements; refused when the stock has been used. */
    @Transactional
    public PurchaseEntryDetail reverse(UUID id, String reasonText, long version) {
        permissions.require(REVERSE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        String reason = reasonText == null ? "" : reasonText.trim();
        if (reason.length() < 3 || reason.length() > 200) {
            throw bad("PURCHASE_REVERSE_REASON_INVALID", "Say why (3 to 200 characters).", "reason");
        }
        Header h = lock(tenantId, id, version, "POSTED", "Only a posted invoice can be reversed.");
        orders.usableBranches(tenantId).stream().filter(b -> b.id().equals(h.branchId())).findFirst()
                .orElseThrow(() -> bad("PURCHASE_BRANCH_INVALID", "You don't work at this invoice's branch.", null));
        stock.reverse(tenantId, h.branchId(), id, userId);
        store.markReversed(tenantId, id, reason, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.PURCHASE_INVOICE, id,
                "Reversed purchase invoice " + h.docNo() + ": " + reason));
        events.publishEvent(new PurchaseReversed(tenantId, h.branchId(), id, h.docNo(),
                LocalDate.now(clock.withZone(BUSINESS_ZONE))));
        return detail(tenantId, id);
    }

    private Header lock(UUID tenantId, UUID id, long version, String status, String wrongStatus) {
        Header h = store.find(tenantId, id, true).orElseThrow(PurchaseEntryService::notFound);
        if (h.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!status.equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_STATUS_CONFLICT", wrongStatus);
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

    /** Base units in one pack: 1 unless the medicine has a loose unit with a conversion from its pack unit. */
    private BigDecimal unitsPerPack(ItemFacts item) {
        if (item.packUnitId() == null || item.looseUnitId() == null) {
            return BigDecimal.ONE;
        }
        return conversions.factor(item.packUnitId(), item.looseUnitId()).orElseThrow(() -> bad(
                "PURCHASE_UNIT_CONVERSION_MISSING",
                "Set how many loose units are in a pack of " + item.name() + " under Unit conversion.", null));
    }

    private List<Checked> check(UUID tenantId, UUID supplierId, List<PurchaseLineInput> in, LocalDate invoiceDate, LocalDate today,
            boolean chargesTax) {
        if (in == null || in.isEmpty() || in.size() > limits.maxLines()) {
            throw bad("PURCHASE_LINES_INVALID", "Add from 1 to " + limits.maxLines() + " lines.", "lines");
        }
        var items = store.items(tenantId, in.stream().map(PurchaseLineInput::itemId)
                .filter(java.util.Objects::nonNull).distinct().toList().isEmpty() ? List.of(new UUID(0, 0))
                        : in.stream().map(PurchaseLineInput::itemId).filter(java.util.Objects::nonNull).distinct()
                                .toList());
        var schemes = schemes(tenantId, supplierId, items.keySet(), invoiceDate);
        List<Checked> out = new ArrayList<>();
        for (int i = 0; i < in.size(); i++) {
            PurchaseLineInput l = in.get(i);
            String at = "Line " + (i + 1) + ": ";
            ItemFacts item = items.get(l.itemId());
            if (item == null || !item.active()) {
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
            out.add(new Checked(item, batch, expiry, qty, free, rate, mrp, ptr, pts, selling, scheme, discount, cash, special,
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
    private Map<UUID, BigDecimal[]> schemes(UUID tenantId, UUID supplierId, java.util.Collection<UUID> itemIds,
            LocalDate on) {
        Map<UUID, BigDecimal[]> out = new java.util.HashMap<>(store.freeQtySchemes(tenantId, itemIds, on));
        for (var c : contracts.valid(tenantId, supplierId, itemIds, on)) {
            if (c.schemeBuy() != null) {
                out.put(c.itemId(), new BigDecimal[] {c.schemeBuy(), c.schemeFree()});
            }
        }
        return out;
    }

    private BigDecimal gstRate(ItemFacts item, LocalDate on, String at, int i) {
        var rate = (item.hsn() == null ? java.util.Optional.<TaxRateDirectory.Rate>empty()
                : taxRates.forHsn(item.hsn(), on))
                .or(() -> item.taxRateId() == null ? java.util.Optional.empty() : taxRates.rate(item.taxRateId()))
                .orElseThrow(() -> line(at + "set the HSN and GST of " + item.name() + " first.", i, "itemId"));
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

    private PurchaseEntryDetail detail(UUID tenantId, UUID id) {
        Header h = store.find(tenantId, id, false).orElseThrow(PurchaseEntryService::notFound);
        var rows = store.lines(tenantId, id);
        List<PurchaseEntryLine> lines = rows.stream().map(l -> new PurchaseEntryLine(l.lineNo(),
                l.itemId(), l.itemCode(), l.itemName(), l.batchNo(),
                l.expiry() == null ? null : String.format("%02d/%d", l.expiry().getMonthValue(), l.expiry().getYear()),
                plain(l.qty()), plain(l.freeQty()), plain(l.rate()), plain(l.mrp()), plain(l.ptr()), plain(l.pts()),
                plain(l.sellingRate()), plain(l.schemePct()), plain(l.discountPct()), plain(l.cashDiscountPct()),
                plain(l.specialDiscountPct()), plain(l.gstRate()),
                money(l.taxable()), money(l.cgst()), money(l.sgst()), money(l.igst()), money(l.total()))).toList();
        return new PurchaseEntryDetail(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.supplierId(),
                h.supplierName(), h.supplierInvoiceNo(), h.supplierInvoiceDate(), h.status(), h.notes(),
                money(h.taxable()), money(h.cgst()), money(h.sgst()), money(h.igst()), money(h.discount()),
                money(h.freight()), money(h.otherCharges()), money(h.roundOff()), money(h.grandTotal()), h.postedAt(), h.reversedAt(), h.reverseReason(),
                h.version(), lines, deviations(tenantId, h, rows),
                store.lookAlikes(tenantId, h.supplierId(), h.id(), h.supplierInvoiceNo(), h.supplierInvoiceDate(),
                        h.grandTotal()),
                store.gstStatus(tenantId, h.supplierId()).filter(g -> !"ACTIVE".equals(g[0]))
                        .map(g -> "The GST portal showed this supplier's GSTIN as " + g[0].toLowerCase() + " when it was checked on "
                                + g[1] + ". Input tax on this bill may not be claimable.").orElse(null));
    }

    /** Lines that break the supplier's rate contract on the invoice date (PTY-14): flagged, never blocked. */
    private List<RateContractRules.Deviation> deviations(UUID tenantId, Header h, List<PurchaseEntryStore.Line> rows) {
        var valid = contracts.valid(tenantId, h.supplierId(),
                rows.stream().map(PurchaseEntryStore.Line::itemId).distinct().toList(), h.supplierInvoiceDate());
        List<RateContractRules.Deviation> out = new ArrayList<>();
        for (var l : rows) {
            valid.stream().filter(c -> c.itemId().equals(l.itemId())).findFirst().ifPresent(c -> out.addAll(
                    RateContractRules.check(l.lineNo(), new RateContractRules.Terms(c.agreedRate(), c.discountPct(),
                            c.schemeBuy(), c.schemeFree()), l.rate(), l.discountPct(), l.qty(), l.freeQty())));
        }
        return out;
    }

    private static Map<String, Object> snapshot(PurchaseEntryDetail d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", d.docNo());
        m.put("supplierInvoiceNo", d.supplierInvoiceNo());
        m.put("lines", d.lines().size());
        m.put("grandTotal", d.grandTotal());
        return m;
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_INVOICE_NOT_FOUND",
                "This purchase invoice doesn't exist.");
    }

    private static MarunthagamException duplicate() {
        return new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_DUPLICATE_SUPPLIER_INVOICE",
                "This supplier invoice number has already been entered this year.");
    }

    private static MarunthagamException line(String message, int index, String field) {
        return bad("PURCHASE_LINE_INVALID", message, "lines[" + index + "]." + field);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        return field == null ? e : e.setProperty("field", field);
    }
}
