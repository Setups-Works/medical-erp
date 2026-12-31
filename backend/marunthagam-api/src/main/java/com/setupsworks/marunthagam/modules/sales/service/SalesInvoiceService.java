package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.GstCalculator;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockIssues;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.TenderAccounts;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceRules.StatusFilter;
import com.setupsworks.marunthagam.modules.sales.domain.SellerTax;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceStore;
import com.setupsworks.marunthagam.modules.sales.repository.TradeInvoiceStore;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales invoices (POS-20, /sales/invoices), read side only: the list. POS billing, posting, credit notes and
 * printing are not built, so no invoice can exist yet and in practice the list is empty.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>Drafts are never listed. ALL means posted and cancelled.</li>
 * <li>The summary covers the whole filtered set, not just the page. {@code netTotal} leaves cancelled invoices out
 * (a cancelled invoice is reversed by its credit note); {@code invoiceCount} counts them.</li>
 * <li>Invoices of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the document number, the customer's name and the customer's GSTIN.</li>
 * <li>From / to are on the invoice date (an India business day); both given, they may cover at most
 * {@code meno.sales.invoice-max-range-days} days.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * </ul>
 */
@Service
public class SalesInvoiceService {

    public static final String VIEW = "sales.invoice.view";
    public static final String CREATE = "sales.invoice.create";
    public static final String POST = "sales.invoice.post";
    /** Money is shown at the stored scale: numeric(18,4). */
    static final int MONEY_SCALE = 4;

    /** What can be done with an invoice from the list, and what to do instead when it can't. */
    public enum ActionKey {
        REPRINT("Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."),
        SHARE("Open the invoice and print it, or save the print as a PDF to share."),
        CANCEL("A posted invoice is never cancelled. Make a sales return: posting it raises the credit note.");

        private final String reason;

        ActionKey(String reason) {
            this.reason = reason;
        }
    }

    /** Actions of the details page. Share is split by channel (POS-11 WhatsApp and SMS). */
    public enum DetailActionKey {
        REPRINT("Only a posted invoice can be printed. A cancelled invoice is reversed by its credit note."),
        SHARE_WHATSAPP("Only a posted invoice with a named customer can be sent."),
        SHARE_SMS("Only a posted invoice with a named customer can be sent."),
        CANCEL("Only a posted invoice can be cancelled, by a sales return.");

        private final String reason;

        DetailActionKey(String reason) {
            this.reason = reason;
        }
    }

    private final SalesInvoiceStore store;
    private final PermissionChecker permissions;
    private final SalesProperties properties;
    private final PartyDiscounts partyDiscounts;
    private final StockIssues stockIssues;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final com.setupsworks.marunthagam.modules.tenancy.api.LookupLists lookups;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final CreditGate credit;
    private final CustomerDues dues;
    private final TenderAccounts tenders;
    private final CustomerLookup customers;
    private final DistributorRateService distributorRates;
    private final PrescriptionCheck prescriptions;

    private final SellerTaxes sellerTax;
    private final TradeInvoiceFacts tradeFacts;
    private final TradeInvoiceStore tradeStore;
    private final ProhibitedStock prohibited;

    SalesInvoiceService(SalesInvoiceStore store, PermissionChecker permissions, SalesProperties properties,
            PartyDiscounts partyDiscounts, StockIssues stockIssues, FinancialYearLookup years,
            NumberSeriesFacade numbers, SettingsFacade settings, com.setupsworks.marunthagam.modules.tenancy.api.LookupLists lookups,
            AuditRecorder audit, Clock clock,
            ApplicationEventPublisher events, CreditGate credit, CustomerDues dues, TenderAccounts tenders,
            CustomerLookup customers, DistributorRateService distributorRates, PrescriptionCheck prescriptions, SellerTaxes sellerTax,
            TradeInvoiceFacts tradeFacts, TradeInvoiceStore tradeStore, ProhibitedStock prohibited) {
        this.prohibited = prohibited;
        this.tradeFacts = tradeFacts;
        this.tradeStore = tradeStore;
        this.sellerTax = sellerTax;
        this.prescriptions = prescriptions;
        this.customers = customers;
        this.distributorRates = distributorRates;
        this.lookups = lookups;
        this.credit = credit;
        this.dues = dues;
        this.tenders = tenders;
        this.store = store;
        this.permissions = permissions;
        this.properties = properties;
        this.partyDiscounts = partyDiscounts;
        this.stockIssues = stockIssues;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    @Schema(name = "SalesInvoiceSummary")
    public record InvoiceSummary(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
            String customerName, String customerGstin, UUID partyId, String status, String saleType, long lineCount,
            String gross, String discount, String taxable, String tax, String roundOff, String net, Instant postedAt) {
    }

    @Schema(name = "SalesInvoiceTotals")
    public record Totals(long invoiceCount, String netTotal, long cancelledCount) {
    }

    @Schema(name = "SalesInvoiceAction")
    public record Action(ActionKey key, boolean available, String reason) {
    }

    /** API_GUIDELINES.md page envelope plus the summary of the whole filtered set and the (not built) actions. */
    @Schema(name = "SalesInvoicePage")
    public record InvoicePage(List<InvoiceSummary> items, int page, int size, long totalItems, int totalPages,
            Totals summary, List<Action> actions) {
    }

    @Schema(name = "SalesInvoiceDetailCustomer")
    public record DetailCustomer(UUID partyId, String name, String gstin) {
    }

    @Schema(name = "SalesInvoiceDetailLine")
    public record DetailLine(UUID id, int lineNo, UUID itemId, String itemName, String batchNo, LocalDate expiryDate,
            String qty, String freeQty, String mrp, String rate, String discountPct, String discount, String gstRate,
            String taxable, String cgst, String sgst, String igst, String lineTotal, String hsnCode) {
    }

    /** {@code tax} = CGST + SGST + IGST + cess; {@code net} = grand total after round-off (same as the list). */
    @Schema(name = "SalesInvoiceDetailTotals")
    public record DetailTotals(String gross, String discount, String taxable, String cgst, String sgst, String igst,
            String cess, String tax, String roundOff, String net) {
    }

    @Schema(name = "SalesInvoiceDetailAction")
    public record DetailAction(DetailActionKey key, boolean available, String reason) {
    }

    @Schema(name = "SalesInvoiceDetail")
    public record InvoiceDetail(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName,
            UUID companyId, String companyName, String status, String saleType, DetailCustomer customer,
            String paymentMode, String printTemplate, boolean compositionScheme, boolean billOfSupply,
            String tcsPct, String tcsAmount, String tdsPct, String tdsAmount, String buyerDl, String sellerDl,
            UUID pharmacistId, String pharmacistName, String pharmacistRegNo, String pharmacistCouncilState,
            List<DetailLine> lines, DetailTotals totals, Instant postedAt, Instant cancelledAt,
            String cancelReason, String createdByName, long version, List<DetailAction> actions,
            DetailCounter counter) {
    }

    /** What a counter bill adds: walk-in details, doctor, services (POS-26) and the state supplied to (GST-01). Any may be empty. */
    public record DetailCounter(String mobile, Integer age, String gender, String address, String doctorName,
            String placeOfSupply, List<DetailService> services, String servicesTotal) {
    }

    public record DetailService(int lineNo, String name, String sacCode, String qty, String rate, String gstRate,
            String taxable, String cgst, String sgst, String igst, String lineTotal) {
    }

    /** {@code saleType}: RETAIL or WHOLESALE; null or blank = both. */
    public record Filters(String q, String status, String saleType, UUID partyId, UUID branchId, LocalDate from, LocalDate to) {
    }

    /**
     * {@code replacement}: the line replaces returned goods (RET-07); the combined distributor bill shows it in its own section.
     * {@code agreedRate}: the rate before GST a sales order already agreed; null = work it out.
     */
    public record CreateLine(UUID itemId, UUID batchId, String qty, String discountPct,
            String cashDiscountPct, String specialDiscountPct, boolean replacement, BigDecimal agreedRate) {
        public CreateLine(UUID itemId, UUID batchId, String qty, String discountPct, String cashDiscountPct, String specialDiscountPct, boolean replacement) {
            this(itemId, batchId, qty, discountPct, cashDiscountPct, specialDiscountPct, replacement, null);
        }

        public CreateLine(UUID itemId, UUID batchId, String qty, String discountPct, String cashDiscountPct, String specialDiscountPct) {
            this(itemId, batchId, qty, discountPct, cashDiscountPct, specialDiscountPct, false);
        }
    }

    /** One additional charge (DOC-06): the kind (invoice_charge_kind list) and the amount before GST. */
    public record ChargeInput(String kind, String amount) {}

    public record CreateInvoice(UUID partyId, UUID branchId, String saleType, String paymentMode,
            String printTemplate, boolean compositionScheme, String tcsPct, String tcsAmount,
            String tdsPct, String tdsAmount, UUID pharmacistId, List<CreateLine> lines, List<ChargeInput> charges) {
        public CreateInvoice(UUID partyId, UUID branchId, String saleType, String paymentMode,
                String printTemplate, boolean compositionScheme, String tcsPct, String tcsAmount,
                String tdsPct, String tdsAmount, UUID pharmacistId, List<CreateLine> lines) {
            this(partyId, branchId, saleType, paymentMode, printTemplate, compositionScheme, tcsPct, tcsAmount, tdsPct, tdsAmount, pharmacistId, lines, null);
        }
    }

    public record PrintTemplateOption(String code, String name, String paperSize) {}

    public record SavedInvoice(InvoiceDetail invoice, boolean replayed) {}
    public record CreateResult(UUID id, long version, boolean replayed) {}

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final java.util.regex.Pattern PERCENT = java.util.regex.Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final java.util.regex.Pattern QTY = java.util.regex.Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** Rounding a rate to paise may put rate + GST a paisa over the MRP; more than that is a wrong rate. */
    private static final BigDecimal MRP_SLACK = new BigDecimal("0.01");
    private static final java.util.regex.Pattern PERCENT_AMOUNT = java.util.regex.Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");

    @Transactional(readOnly = true)
    public List<PrintTemplateOption> printTemplates() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.printTemplates(tenantId).stream()
                .map(t -> new PrintTemplateOption(t.code(), t.name(), t.paperSize())).toList();
    }

    /** Saves a draft invoice. Replaying the same key returns the original id. */
    @Transactional
    public CreateResult create(CreateInvoice in, UUID idempotencyKey) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            var earlier = store.findByKey(tenantId, userId, idempotencyKey);
            if (earlier.isPresent()) return new CreateResult(earlier.get(), 0, true);
        }
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > 500) {
            throw bad("SALES_INVOICE_LINE_REQUIRED", "Add at least one line (up to 500).", "lines");
        }
        var branch = store.branch(tenantId, in.branchId()).orElseThrow(
                () -> bad("SALES_BRANCH_NOT_FOUND", "Choose one of your branches.", "branchId"));
        if (in.pharmacistId() == null) {
            throw bad("SALES_PHARMACIST_REQUIRED", "Choose the pharmacist on duty.", "pharmacistId");
        }
        var pharmacist = store.pharmacist(tenantId, branch.id(), in.pharmacistId()).orElseThrow(
                () -> bad("SALES_PHARMACIST_INVALID",
                        "Choose an active pharmacist who works at this branch.", "pharmacistId"));
        String saleType = in.saleType() == null ? "RETAIL" : in.saleType().trim().toUpperCase(java.util.Locale.ROOT);
        if (!saleType.equals("RETAIL") && !saleType.equals("WHOLESALE")) {
            throw bad("SALES_SALE_TYPE_INVALID", "Choose retail or wholesale.", "saleType");
        }
        if (in.compositionScheme() && !settings.flag("taxation.composition.enabled")) {
            throw bad("SALES_COMPOSITION_DISABLED",
                    "Composition-scheme billing is off for this tenant. Turn on the configuration before using a bill of supply.",
                    "compositionScheme");
        }
        // The firm's registration decides: a composition dealer or an unregistered firm collects no GST.
        SellerTax seller = sellerTax.ofBranch(tenantId, branch.id());
        boolean composition = in.compositionScheme() || seller.composition();
        boolean billOfSupply = composition || !seller.chargesTax();
        String printTemplate = in.printTemplate() == null ? "A4" : in.printTemplate().trim().toUpperCase(java.util.Locale.ROOT);
        if (!store.templateExists(tenantId, printTemplate)) {
            throw bad("SALES_PRINT_TEMPLATE_INVALID", "Choose an available invoice print template.", "printTemplate");
        }

        SalesInvoiceStore.PartyFacts party = null;
        if (in.partyId() != null) {
            party = store.party(tenantId, in.partyId()).orElseThrow(
                    () -> bad("SALES_CUSTOMER_NOT_FOUND", "Choose one of your active customers or retailers.", "partyId"));
            requireValidRetailerLicence(tenantId, in.partyId(), "partyId");
        }
        BigDecimal tcsPct = percent(in.tcsPct(), "tcsPct");
        BigDecimal tdsPct = percent(in.tdsPct(), "tdsPct");
        BigDecimal tcsAmount = percentAmount(in.tcsAmount(), "tcsAmount");
        BigDecimal tdsAmount = percentAmount(in.tdsAmount(), "tdsAmount");
        if ((tcsPct.signum() != 0 || tcsAmount.signum() != 0 || tdsPct.signum() != 0 || tdsAmount.signum() != 0)
                && !settings.flag("taxation.tcs_tds.enabled")) {
            throw bad("SALES_TCS_TDS_DISABLED",
                    "TCS/TDS fields are off for this tenant. Turn on the configuration before entering them.",
                    "tcsPct");
        }

        requirePrescription(saleType, branch.id(), in.lines().stream().map(CreateLine::itemId).toList());
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        var fy = years.forBranchOn(branch.id(), today).orElseThrow(
                () -> bad("SALES_NO_FINANCIAL_YEAR", "There is no financial year for today's date.", null));
        UUID id = Uuids.v7();
        String docNo = numbers.next(branch.id(), "INV", fy.id(), null).number();
        List<SalesInvoiceStore.CreateLine> rows = new java.util.ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        String branchState = store.branchState(tenantId, branch.id()).orElse(null);
        // The buyer's GSTIN state, else the state of their billing address: a buyer without a GSTIN in another state is still inter-state.
        String partyState = party == null ? branchState
                : customers.taxPlace(tenantId, party.id()).map(CustomerLookup.TaxPlace::stateCode).orElse(branchState);
        boolean intra = partyState != null && partyState.equals(branchState);
        if (seller.composition() && partyState != null && branchState != null && !intra) {
            throw PosBillService.compositionInterState();
        }

        // The counter's rule (PosBillService): expired stock and the business's safety days before expiry never sell.
        LocalDate lastBlocked = today.minusDays(1).plusDays(settings.number("stock.expiry_block_days"));
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId,
                in.lines().stream().map(CreateLine::itemId).distinct().toList());
        for (int i = 0; i < in.lines().size(); i++) {
            final int index = i;
            CreateLine inLine = in.lines().get(i);
            var item = store.item(tenantId, inLine.itemId()).orElseThrow(
                    () -> bad("SALES_ITEM_INVALID", "Choose an active medicine.", "lines[" + index + "].itemId"));
            var batch = store.batch(tenantId, branch.id(), inLine.batchId()).orElseThrow(
                    () -> bad("SALES_BATCH_INVALID", "Choose a batch from this branch.", "lines[" + index + "].batchId"));
            if (!inLine.itemId().equals(batch.itemId())) {
                throw bad("SALES_BATCH_INVALID", "Batch " + batch.batchNo() + " is not a batch of " + item.name() + ".", "lines[" + i + "].batchId");
            }
            if (!"ACTIVE".equals(batch.status())) {
                throw bad("SALES_BATCH_BLOCKED", "Batch " + batch.batchNo() + " is " + ("RECALLED".equals(batch.status()) ? "recalled" : "blocked")
                        + ", so it can't be sold.", "lines[" + i + "].batchId");
            }
            ProhibitedStock.covering(listed, inLine.itemId(), batch.batchNo()).ifPresent(e -> {
                throw bad("INVENTORY_ITEM_PROHIBITED", item.name() + " " + e.reason() + ", so it can't be sold.", "lines[" + index + "].batchId");
            });
            if (batch.mrp() == null) {
                throw bad("SALES_MRP_MISSING", "Set the MRP on this batch before billing.", "lines[" + i + "].batchId");
            }
            if (batch.expiry().isBefore(today)) {
                throw bad("SALES_BATCH_EXPIRED", "Batch " + batch.batchNo() + " has expired.", "lines[" + i + "].batchId");
            }
            if (!batch.expiry().isAfter(lastBlocked)) {
                throw bad("SALES_BATCH_EXPIRED", "Batch " + batch.batchNo() + " expires on " + batch.expiry()
                        + ", too soon to sell under your expiry setting.", "lines[" + i + "].batchId");
            }
            BigDecimal qty = decimal(inLine.qty(), QTY, "Enter quantity with up to 3 decimals.", "lines[" + i + "].qty");
            if (qty.signum() <= 0) throw bad("SALES_QTY_INVALID", "Quantity must be greater than zero.", "lines[" + i + "].qty");
            if (batch.stock().compareTo(qty) < 0) throw bad("INVENTORY_INSUFFICIENT_STOCK",
                    "Not enough stock is available for batch " + batch.batchNo() + ".", "lines[" + i + "].batchId");
            BigDecimal lineDiscountPct = inLine.discountPct() == null || inLine.discountPct().isBlank()
                    ? party == null ? BigDecimal.ZERO : nullToZero(party.discountPct())
                    : percent(inLine.discountPct(), "lines[" + i + "].discountPct");
            BigDecimal cashPct = inLine.cashDiscountPct() == null || inLine.cashDiscountPct().isBlank()
                    ? nullToZero(party == null ? null : party.cashDiscountPct())
                    : percent(inLine.cashDiscountPct(), "lines[" + i + "].cashDiscountPct");
            BigDecimal specialPct = inLine.specialDiscountPct() == null || inLine.specialDiscountPct().isBlank()
                    ? nullToZero(party == null ? null : party.specialDiscountPct())
                    : percent(inLine.specialDiscountPct(), "lines[" + i + "].specialDiscountPct");
            BigDecimal gstRate = item.gstRate();
            if (gstRate == null) {
                throw bad("SALES_TAX_RATE_MISSING", "There is no GST rate for " + item.name() + ". Set its HSN code and rate first.", "lines[" + i + "].itemId");
            }
            // A bill of supply carries no tax, so nothing is added to a trade rate or taken out of the MRP.
            BigDecimal charged = billOfSupply ? BigDecimal.ZERO : gstRate;
            boolean wholesale = saleType.equals("WHOLESALE");
            BigDecimal rate = wholesale ? tradeRate(tenantId, in.partyId(), inLine, batch, charged) : batch.mrp();
            if (wholesale && rate.multiply(charged.add(HUNDRED)).divide(HUNDRED, 4, RoundingMode.HALF_UP).subtract(batch.mrp()).compareTo(MRP_SLACK) > 0) {
                throw bad("SALES_ABOVE_MRP", item.name() + ", batch " + batch.batchNo() + ": the rate with GST is above the MRP. Correct the PTR or the price list first.", "lines[" + i + "].batchId");
            }
            GstCalculator.LineResult priced = GstCalculator.line(
                    new GstCalculator.LineInput(rate, qty, lineDiscountPct, null, charged, cashPct, specialPct),
                    wholesale ? GstCalculator.PriceMode.EXCLUSIVE : GstCalculator.PriceMode.MRP_INCLUSIVE, intra,
                    GstCalculator.SplitRounding.CGST_FIRST);
            BigDecimal lineGross = priced.gross().setScale(4, RoundingMode.HALF_UP);
            BigDecimal lineTaxable = priced.taxable().setScale(4, RoundingMode.HALF_UP);
            BigDecimal lineTotal = priced.total().setScale(4, RoundingMode.HALF_UP);
            // Trade, cash and special discount together: what the gross lost before GST was added (wholesale) or taken out (retail).
            BigDecimal lineDiscount = lineGross.subtract(wholesale ? lineTaxable : lineTotal);
            BigDecimal lineCgst = priced.cgst();
            BigDecimal lineSgst = priced.sgst();
            BigDecimal lineIgst = priced.igst();
            cgst = cgst.add(lineCgst);
            sgst = sgst.add(lineSgst);
            igst = igst.add(lineIgst);
            gross = gross.add(lineGross);
            discount = discount.add(lineDiscount);
            taxable = taxable.add(lineTaxable);
            rows.add(new SalesInvoiceStore.CreateLine(Uuids.v7(), i + 1, inLine.itemId(), item.name(),
                    batch.id(), batch.batchNo(), batch.expiry(), qty, BigDecimal.ZERO, batch.mrp(),
                    rate, lineDiscountPct, cashPct, specialPct, lineDiscount, charged,
                    lineTaxable, lineCgst, lineSgst, lineIgst, lineTotal));
        }
        // DOC-06: additional charges, taxed as the setting says, part of the posted totals and posted to their own ledger.
        List<SalesInvoiceStore.ChargeRow> chargeRows = new java.util.ArrayList<>();
        BigDecimal chargesTotal = BigDecimal.ZERO;
        BigDecimal chargesGstTotal = BigDecimal.ZERO;
        if (in.charges() != null && !in.charges().isEmpty()) {
            java.util.Set<String> kinds = lookups.options("invoice_charge_kind").stream().map(com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem::code).collect(java.util.stream.Collectors.toSet());
            BigDecimal gstRate = BigDecimal.ZERO;
            if (!billOfSupply && "HIGHEST_LINE_RATE".equals(settings.option("billing.charges_gst"))) {
                gstRate = rows.stream().map(SalesInvoiceStore.CreateLine::gstRate).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            }
            java.util.Set<String> seenKinds = new java.util.HashSet<>();
            for (int i = 0; i < in.charges().size(); i++) {
                ChargeInput c = in.charges().get(i);
                String kind = c.kind() == null ? "" : c.kind().trim().toUpperCase(java.util.Locale.ROOT);
                if (!kinds.contains(kind) || !seenKinds.add(kind)) {
                    throw bad("SALES_CHARGE_KIND_INVALID", "Choose each kind of charge once, from the list.", "charges[" + i + "].kind");
                }
                BigDecimal amount = decimal(c.amount(), PERCENT_AMOUNT, "Enter the charge with up to 2 decimals.", "charges[" + i + "].amount").setScale(4, RoundingMode.HALF_UP);
                if (amount.signum() <= 0 || amount.compareTo(new BigDecimal("9999999999")) > 0) {
                    throw bad("SALES_CHARGE_AMOUNT_INVALID", "A charge must be above 0.", "charges[" + i + "].amount");
                }
                BigDecimal gst = amount.multiply(gstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP).setScale(4, RoundingMode.HALF_UP);
                chargeRows.add(new SalesInvoiceStore.ChargeRow(Uuids.v7(), kind, amount, gstRate, gst));
                chargesTotal = chargesTotal.add(amount);
                chargesGstTotal = chargesGstTotal.add(gst);
            }
            if (intra) {
                BigDecimal half = chargesGstTotal.divide(new BigDecimal("2"), 4, RoundingMode.HALF_UP);
                cgst = cgst.add(half);
                sgst = sgst.add(chargesGstTotal.subtract(half));
            } else {
                igst = igst.add(chargesGstTotal);
            }
        }
        cgst = cgst.setScale(4, RoundingMode.HALF_UP);
        sgst = sgst.setScale(4, RoundingMode.HALF_UP);
        igst = igst.setScale(4, RoundingMode.HALF_UP);
        taxable = taxable.setScale(4, RoundingMode.HALF_UP);
        // TCS is collected on top; TDS is what the buyer holds back when paying, so it is recorded but never raises the invoice.
        BigDecimal netBeforeAdjustments = taxable.add(chargesTotal).add(cgst).add(sgst).add(igst).add(tcsAmount).setScale(4, RoundingMode.HALF_UP);
        // CALCULATIONS.md §3: to the nearest rupee while the setting is on, the same as the counter.
        BigDecimal net = netBeforeAdjustments.setScale(settings.flag("pricing.round_grand_total") ? 0 : 2, RoundingMode.HALF_UP).setScale(4, RoundingMode.HALF_UP);
        BigDecimal roundOff = net.subtract(netBeforeAdjustments).setScale(4, RoundingMode.HALF_UP);

        var h = new SalesInvoiceStore.CreateHeader(id, branch.id(), branch.companyId(), fy.id(), docNo, today,
                saleType, in.partyId(), party == null ? null : party.name(),
                party == null ? null : party.gstin(), in.paymentMode(), gross, discount, taxable,
                cgst, sgst, igst, BigDecimal.ZERO, roundOff, net, printTemplate, composition,
                billOfSupply, tcsPct, tcsAmount, tdsPct, tdsAmount,
                party == null ? null : party.dlNo(), store.branchDl(tenantId, branch.id(), saleType.equals("WHOLESALE") ? "DRUG_WHOLESALE" : "DRUG_RETAIL").orElse(null),
                pharmacist.id(), pharmacist.name(), pharmacist.regNo(), pharmacist.councilState());
        store.insert(tenantId, h, rows, partyState, idempotencyKey, userId, clock.instant());
        List<Integer> replacementLines = new java.util.ArrayList<>();
        for (int i = 0; i < in.lines().size(); i++) {
            if (in.lines().get(i).replacement()) {
                replacementLines.add(i + 1);
            }
        }
        store.saveExtras(tenantId, id, chargeRows, chargesTotal, chargesGstTotal, replacementLines);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_INVOICE, id,
                "Created draft sales invoice " + docNo));
        return new CreateResult(id, 0, false);
    }

    /** POS-06: this page takes no prescription, so a retail sale of a medicine that needs one is refused; it is billed at the counter. */
    private void requirePrescription(String saleType, UUID branchId, List<UUID> itemIds) {
        if ("RETAIL".equals(saleType)) {
            prescriptions.enforce(branchId, itemIds.stream().filter(java.util.Objects::nonNull).distinct().toList(), null);
        }
    }

    /**
     * The wholesale rate before GST: what the order agreed, else the customer's price list or its margin rule (PRC-02, PRC-03), else
     * the batch's PTR, else the MRP without its GST, so a retailer is never billed above the MRP.
     */
    private BigDecimal tradeRate(UUID tenantId, UUID partyId, CreateLine line, SalesInvoiceStore.BatchFacts batch, BigDecimal gstRate) {
        if (line.agreedRate() != null) {
            return line.agreedRate();
        }
        if (partyId != null) {
            String listed = distributorRates.resolve(tenantId, partyId, line.itemId()).rate();
            if (listed != null) {
                return new BigDecimal(listed);
            }
        }
        return batch.ptr() != null && batch.ptr().signum() > 0 ? batch.ptr()
                : batch.mrp().multiply(HUNDRED).divide(gstRate.add(HUNDRED), 4, RoundingMode.HALF_UP);
    }

    /**
     * PTY-04: when the tenant turns on {@code sales.block_expired_retailer_licence} (off by default, confidence C in RESEARCHED_ANSWERS.md), a sale to a retailer needs a drug
     * licence that has not ended; a retailer with none on file is refused too. Customers (walk-in patients) are not checked.
     */
    private void requireValidRetailerLicence(UUID tenantId, UUID partyId, String field) {
        if (!settings.flag("sales.block_expired_retailer_licence")) {
            return;
        }
        var state = store.retailerLicence(tenantId, partyId).orElse(null);
        if (state == null || !state.retailer()) {
            return;
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (state.validTo() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_RETAILER_LICENCE_MISSING", "This retailer has no drug licence on file. Add it on the retailer's page before selling.").setProperty("field", field);
        }
        if (state.validTo().isBefore(today)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_RETAILER_LICENCE_EXPIRED", "This retailer's drug licence ended on " + state.validTo() + ". Renew it on the retailer's page before selling.").setProperty("field", field);
        }
    }

    /** Posts a draft and consumes exactly the invoice quantity from each batch. */
    @Transactional
    public InvoiceDetail post(UUID id, long version) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        var header = store.draftHeader(tenantId, id).orElseThrow(
                () -> bad("SALES_INVOICE_STATUS_CONFLICT", "Only a draft invoice can be posted.", null));
        // PTY-04: the retailer's drug licence may have run out since the draft was made.
        if (header.partyId() != null) {
            requireValidRetailerLicence(tenantId, header.partyId(), null);
        }
        // The schedule rule may have been confirmed since the draft was made (POS-06).
        requirePrescription(header.saleType(), header.branchId(), store.lines(tenantId, id).stream().map(SalesInvoiceStore.Line::itemId).toList());
        // PTY-07 / PTY-34: an invoice left on the customer's account passes the credit rules before anything is written.
        if (tenders.onAccount(tenantId, header.partyId(), header.paymentMode())) {
            CreditGate.Decision decision = credit.enforce(tenantId, header.partyId(),
                    dues.of(tenantId, header.partyId()).outstanding(), BigDecimal.ZERO, header.net(), id);
            if (!decision.allowed()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CREDIT_LIMIT_EXCEEDED",
                        decision.refusal(header.customerName()) + " Ask a manager for an override.")
                        .setProperty("field", "paymentMode");
            }
        }
        if (!store.post(tenantId, id, version, clock.instant(), userId)) {
            throw bad("COMMON_VERSION_CONFLICT", "This invoice changed. Reload it and try again.", null);
        }
        List<StockIssues.IssueLine> issueLines = new java.util.ArrayList<>();
        for (SalesInvoiceStore.Line line : store.lines(tenantId, id)) {
            if (line.batchId() == null) throw bad("SALES_BATCH_INVALID", "A posted invoice line needs a batch.", null);
            issueLines.add(new StockIssues.IssueLine(line.id(), line.batchId(), line.qty()));
        }
        stockIssues.issue(tenantId, header.branchId(), id, issueLines, userId);
        // DOC-07: the buyer, salesman, due date and dues the paper shows are kept as they are at this moment.
        if (TradeInvoiceFacts.WHOLESALE.equals(header.saleType()) && header.partyId() != null) {
            tradeStore.keep(tenantId, id, tradeFacts.now(tenantId, header.partyId(), header.docDate()));
        }
        events.publishEvent(new SalePosted(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.POST, AuditEntity.SALES_INVOICE, id,
                "Posted sales invoice " + header.docNo()));
        return get(id);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        if (field != null) e.setProperty("field", field);
        return e;
    }

    private static BigDecimal percent(String value, String field) {
        if (value == null || value.isBlank()) return BigDecimal.ZERO;
        String text = value.trim();
        if (!PERCENT.matcher(text).matches()) throw bad("SALES_PERCENT_INVALID",
                "Enter a percentage from 0 to 100, with up to 2 decimals.", field);
        BigDecimal v = new BigDecimal(text);
        if (v.compareTo(HUNDRED) > 0) throw bad("SALES_PERCENT_INVALID",
                "Enter a percentage from 0 to 100, with up to 2 decimals.", field);
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal percentAmount(String value, String field) {
        if (value == null || value.isBlank()) return BigDecimal.ZERO;
        String text = value.trim();
        if (!text.matches("^\\d{1,9}(\\.\\d{1,2})?$")) throw bad("SALES_AMOUNT_INVALID",
                "Enter an amount with up to 2 decimals.", field);
        return new BigDecimal(text).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal decimal(String value, java.util.regex.Pattern pattern,
            String message, String field) {
        if (value == null || value.isBlank() || !pattern.matcher(value.trim()).matches()) {
            throw bad("SALES_DECIMAL_INVALID", message, field);
        }
        return new BigDecimal(value.trim());
    }

    private static BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    @Transactional(readOnly = true)
    public InvoicePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesInvoiceRules.normaliseSearch(f.q());
        if (SalesInvoiceRules.searchTooShort(search)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesInvoiceRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        StatusFilter status = f.status() == null || f.status().isBlank() ? StatusFilter.ALL
                : StatusFilter.parse(f.status()).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                        "SALES_STATUS_INVALID", "Status must be one of " + Arrays.stream(StatusFilter.values())
                                .map(Enum::name).collect(Collectors.joining(", ")) + ".")
                        .setProperty("field", "status"));
        if (!SalesInvoiceRules.rangeValid(f.from(), f.to(), properties.invoiceMaxRangeDays())) {
            String message = f.from().isAfter(f.to()) ? "The 'from' date can't be after the 'to' date."
                    : "Pick a period of at most " + properties.invoiceMaxRangeDays() + " days.";
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DATE_RANGE_INVALID", message)
                    .setProperty("field", "from");
        }
        if (f.branchId() != null && !store.branchExists(tenantId, f.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        if (f.partyId() != null && !store.customerExists(tenantId, f.partyId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        SalesInvoiceStore.Filter filter = new SalesInvoiceStore.Filter(
                status == StatusFilter.ALL ? null : status.name(), saleType(f.saleType()), f.partyId(), f.branchId(),
                search == null ? null : SalesInvoiceStore.likePattern(search), f.from(), f.to());
        SalesInvoiceStore.Summary sum = store.summary(tenantId, filter);
        long total = sum.invoiceCount();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<InvoiceSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SalesInvoiceService::summary)
                        .toList();
        return new InvoicePage(rows, page, size, total, (int) ((total + size - 1) / size),
                new Totals(total, money(sum.netTotal()), sum.cancelledCount()), actions());
    }

    private static String saleType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String type = value.trim().toUpperCase(java.util.Locale.ROOT);
        if (!type.equals("RETAIL") && !type.equals("WHOLESALE")) {
            throw bad("SALES_TYPE_INVALID", "Sale type must be RETAIL or WHOLESALE.", "saleType");
        }
        return type;
    }

    /** One invoice with its lines. A draft, an unknown id and another tenant's id are all the same 404. */
    @Transactional(readOnly = true)
    public InvoiceDetail get(UUID id) {
        permissions.require(VIEW);
        return load(id);
    }

    /** The invoice as the details page shows it, without a permission check: the caller (details, print) checks its own. */
    InvoiceDetail load(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoiceStore.Header h = store.find(tenantId, id).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        List<DetailLine> lines = store.lines(tenantId, id).stream().map(SalesInvoiceService::detailLine).toList();
        BigDecimal tax = h.cgst().add(h.sgst()).add(h.igst()).add(h.cess());
        DetailTotals totals = new DetailTotals(money(h.gross()), money(h.discount()), money(h.taxable()),
                money(h.cgst()), money(h.sgst()), money(h.igst()), money(h.cess()), money(tax), money(h.roundOff()),
                money(h.net()));
        return new InvoiceDetail(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.companyId(),
                h.companyName(), h.status(), h.saleType(),
                new DetailCustomer(h.partyId(), h.customerName(), h.customerGstin()), h.paymentModeLabel(),
                h.printTemplate(), h.composition(), h.billOfSupply(),
                h.tcsPct() == null ? "0.00" : money(h.tcsPct()), h.tcsAmount() == null ? "0.00" : money(h.tcsAmount()),
                h.tdsPct() == null ? "0.00" : money(h.tdsPct()), h.tdsAmount() == null ? "0.00" : money(h.tdsAmount()),
                h.buyerDl(), h.sellerDl(), h.pharmacistId(), h.pharmacistName(),
                h.pharmacistRegNo(), h.pharmacistCouncilState(), lines,
                totals, h.postedAt(), h.cancelledAt(), h.cancelReason(), h.createdByName(), h.version(),
                Arrays.stream(DetailActionKey.values()).map(k -> new DetailAction(k,
                        available(k, h.status().equals("POSTED"), h.partyId() != null), k.reason)).toList(),
                counter(tenantId, id));
    }

    /** Sharing needs someone to send to; cancelling is a sales return, so only what was posted can be. */
    private static boolean available(DetailActionKey key, boolean posted, boolean named) {
        return switch (key) {
            case REPRINT, CANCEL -> posted;
            case SHARE_WHATSAPP, SHARE_SMS -> posted && named;
        };
    }

    private DetailCounter counter(UUID tenantId, UUID id) {
        List<DetailService> services = store.serviceLines(tenantId, id).stream().map(s -> new DetailService(s.lineNo(), s.name(),
                s.sacCode(), money(s.qty()), money(s.rate()), money(s.gstRate()), money(s.taxable()), money(s.cgst()), money(s.sgst()),
                money(s.igst()), money(s.lineTotal()))).toList();
        return store.counter(tenantId, id).map(c -> new DetailCounter(c.mobile(), c.age(), c.gender(), c.address(), c.doctorName(),
                c.placeOfSupply(), services, money(c.servicesTotal()))).orElse(null);
    }

    private static DetailLine detailLine(SalesInvoiceStore.Line l) {
        return new DetailLine(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.batchNo(), l.expiryDate(),
                money(l.qty()), money(l.freeQty()), l.mrp() == null ? null : money(l.mrp()), money(l.rate()),
                money(l.discountPct()), money(l.discount()), money(l.gstRate()), money(l.taxable()), money(l.cgst()),
                money(l.sgst()), money(l.igst()), money(l.lineTotal()), l.hsnCode());
    }

    private static List<Action> actions() {
        return Arrays.stream(ActionKey.values())
                .map(k -> new Action(k, k == ActionKey.REPRINT, k.reason)).toList();
    }

    private static InvoiceSummary summary(SalesInvoiceStore.Row r) {
        return new InvoiceSummary(r.id(), r.docNo(), r.docDate(), r.branchId(), r.branchName(), r.customerName(),
                r.customerGstin(), r.partyId(), r.status(), r.saleType(), r.lineCount(), money(r.gross()), money(r.discount()),
                money(r.taxable()), money(r.tax()), money(r.roundOff()), money(r.net()), r.postedAt());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
