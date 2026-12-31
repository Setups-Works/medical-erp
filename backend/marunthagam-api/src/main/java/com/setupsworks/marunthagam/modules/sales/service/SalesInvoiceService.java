package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.gst.GstCalculator;
import com.setupsworks.marunthagam.common.persistence.SearchText;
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
import com.setupsworks.marunthagam.modules.sales.api.PrescriptionCheck;
import com.setupsworks.marunthagam.modules.sales.api.SalePosted;
import com.setupsworks.marunthagam.modules.sales.api.TenderAccounts;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceAction;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceCharge;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDraft;
import com.setupsworks.marunthagam.modules.sales.domain.InvoiceListAction;
import com.setupsworks.marunthagam.modules.sales.domain.SaleType;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceRules.StatusFilter;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoiceStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesLine;
import com.setupsworks.marunthagam.modules.sales.domain.SellerTax;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceFilter;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceActionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCreatedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailActionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoicePageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTemplateResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceDispatchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReadRepository;
import com.setupsworks.marunthagam.modules.sales.repository.InvoiceReferenceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleBranchRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalePharmacistRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SalesInvoiceRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;


import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales invoices (POS-20, /sales/invoices): the list, the details, and office invoices made as a draft and then posted.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>Drafts are listed only when DRAFT is asked for, without a number. ALL means posted and cancelled.</li>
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

    private final SalesInvoiceRepository invoices;
    private final InvoiceReadRepository reads;
    private final InvoiceReferenceRepository references;
    private final SaleBranchRepository branches;
    private final SalePharmacistRepository pharmacists;
    private final SalesInvoiceMapper mapper;
    private final PermissionChecker permissions;
    private final SalesProperties properties;
    private final StockIssues stockIssues;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final SettingsFacade settings;
    private final LookupLists lookups;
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
    private final ProhibitedStock prohibited;
    private final DispatchDetails dispatchDetails;
    private final InvoiceDispatchRepository dispatches;

    SalesInvoiceService(SalesInvoiceRepository invoices, InvoiceReadRepository reads, InvoiceReferenceRepository references,
            SaleBranchRepository branches, SalePharmacistRepository pharmacists, SalesInvoiceMapper mapper, PermissionChecker permissions, SalesProperties properties,
            StockIssues stockIssues, FinancialYearLookup years,
            NumberSeriesFacade numbers, SettingsFacade settings, LookupLists lookups,
            AuditRecorder audit, Clock clock,
            ApplicationEventPublisher events, CreditGate credit, CustomerDues dues, TenderAccounts tenders,
            CustomerLookup customers, DistributorRateService distributorRates, PrescriptionCheck prescriptions, SellerTaxes sellerTax,
            TradeInvoiceFacts tradeFacts, ProhibitedStock prohibited, DispatchDetails dispatchDetails, InvoiceDispatchRepository dispatches) {
        this.dispatchDetails = dispatchDetails;
        this.dispatches = dispatches;
        this.prohibited = prohibited;
        this.tradeFacts = tradeFacts;
        this.sellerTax = sellerTax;
        this.prescriptions = prescriptions;
        this.customers = customers;
        this.distributorRates = distributorRates;
        this.lookups = lookups;
        this.credit = credit;
        this.dues = dues;
        this.tenders = tenders;
        this.invoices = invoices;
        this.reads = reads;
        this.references = references;
        this.branches = branches;
        this.pharmacists = pharmacists;
        this.mapper = mapper;
        this.permissions = permissions;
        this.properties = properties;
        this.stockIssues = stockIssues;
        this.years = years;
        this.numbers = numbers;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    /** Stand for "any" in the list's query. */
    private static final UUID NOBODY = new UUID(0, 0);
    private static final LocalDate FIRST_DAY = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);

    /** A priced line, before the invoice it goes on exists. */
    record NewLine(int from, SalesLine.Goods goods, BigDecimal qty, SalesLine.Amounts amounts, SalesLine.Terms terms) {
    }

    /** What an invoice comes to. {@code from} of a row: which typed line it is; free goods are a row of their own after the billed one. */
    record Priced(LocalDate day, String partyState, boolean intra, boolean billOfSupply, boolean composition, List<NewLine> rows,
            List<InvoiceCharge.Billed> charges, BigDecimal chargesTotal, BigDecimal chargesGst, SalesInvoice.Totals totals) {
    }

    /** The number a draft made before numbers were given on posting already holds. */
    private record KeptNumber(UUID branchId, UUID fyId, String docNo) {
    }

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern PERCENT = Pattern.compile("^\\d{1,3}(\\.\\d{1,2})?$");
    private static final Pattern QTY = Pattern.compile("^\\d{1,9}(\\.\\d{1,3})?$");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    /** Rounding a rate to paise may put rate + GST a paisa over the MRP; more than that is a wrong rate. */
    private static final BigDecimal MRP_SLACK = new BigDecimal("0.01");
    private static final Pattern PERCENT_AMOUNT = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");

    @Transactional(readOnly = true)
    public List<SalesPrintTemplateResponse> printTemplates() {
        return references.findTemplates(TenantContext.requireTenantId()).stream().map(mapper::toTemplate).toList();
    }

    @Transactional
    public SalesInvoiceCreatedResponse create(SalesInvoiceCreateRequest in, UUID idempotencyKey) {
        return create(mapper.toDraft(in), idempotencyKey);
    }

    /** Saves a draft invoice. Replaying the same key returns the original id. Sales orders come here too, so the permission is checked again. */
    @Transactional
    public SalesInvoiceCreatedResponse create(InvoiceDraft in, UUID idempotencyKey) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            invoices.lockKey("sales-invoice:" + tenantId + ":" + idempotencyKey);
            var earlier = invoices.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                    .filter(i -> userId == null || userId.equals(i.getCreatedBy()));
            if (earlier.isPresent()) {
                return new SalesInvoiceCreatedResponse(earlier.get().getId(), 0, true);
            }
        }
        if (in.lines() == null || in.lines().isEmpty() || in.lines().size() > 500) {
            throw bad("SALES_INVOICE_LINE_REQUIRED", "Add at least one line (up to 500).", "lines");
        }
        KeptNumber kept = in.replacesDraftId() == null ? null : takeOver(tenantId, in.replacesDraftId());
        var branch = branches.findByTenantIdAndId(tenantId, in.branchId()).orElseThrow(
                () -> bad("SALES_BRANCH_NOT_FOUND", "Choose one of your branches.", "branchId"));
        if (in.pharmacistId() == null) {
            throw bad("SALES_PHARMACIST_REQUIRED", "Choose the pharmacist on duty.", "pharmacistId");
        }
        var pharmacist = pharmacists.findByTenantIdAndIdAndActiveTrue(tenantId, in.pharmacistId())
                .filter(p -> p.worksAt(branch.getId())).orElseThrow(
                () -> bad("SALES_PHARMACIST_INVALID",
                        "Choose an active pharmacist who works at this branch.", "pharmacistId"));
        String saleType = typeOfSale(in);
        if (in.compositionScheme() && !settings.flag("taxation.composition.enabled")) {
            throw bad("SALES_COMPOSITION_DISABLED",
                    "Composition-scheme billing is off for this tenant. Turn on the configuration before using a bill of supply.",
                    "compositionScheme");
        }
        String printTemplate = in.printTemplate() == null ? "A4" : in.printTemplate().trim().toUpperCase(Locale.ROOT);
        if (!references.existsByTenantIdAndCodeAndActiveTrue(tenantId, printTemplate)) {
            throw bad("SALES_PRINT_TEMPLATE_INVALID", "Choose an available invoice print template.", "printTemplate");
        }

        InvoiceReferenceRepository.BuyerFacts party = buyer(tenantId, in.partyId());
        if (party != null) {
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

        requirePrescription(saleType, branch.getId(), in.lines().stream().map(InvoiceDraft.Line::itemId).toList());
        Priced priced = price(tenantId, in, false);
        LocalDate today = priced.day();
        var fy = years.forBranchOn(branch.getId(), today).orElseThrow(
                () -> bad("SALES_NO_FINANCIAL_YEAR", "There is no financial year for today's date.", null));
        UUID id = Uuids.v7();
        // The number is given on posting, so a draft that is dropped leaves no gap in the series (CGST Rule 46(b)).
        boolean keepNo = kept != null && kept.branchId().equals(branch.getId()) && kept.fyId().equals(fy.id());
        String docNo = keepNo ? kept.docNo() : SalesInvoice.placeholderNo(id);

        SalesInvoice draft = SalesInvoice.draft(id, tenantId, new SalesInvoice.Place(branch.getId(), branch.getCompanyId(), fy.id(), docNo, today),
                SaleType.valueOf(saleType),
                new SalesInvoice.Buyer(in.partyId(), party == null ? null : party.getName(), party == null ? null : party.getGstin(), priced.partyState(), null),
                priced.totals(), new SalesInvoice.Charged(priced.chargesTotal(), priced.chargesGst()), new SalesInvoice.Withheld(tcsPct, tcsAmount, tdsPct, tdsAmount),
                new SalesInvoice.DrugLicences(party == null ? null : party.getLicenceNo(), references.findSellerLicence(tenantId, branch.getId(),
                        saleType.equals("WHOLESALE") ? "DRUG_WHOLESALE" : "DRUG_RETAIL").orElse(null)),
                in.paymentMode(), printTemplate, new SalesInvoice.Tax(priced.billOfSupply(), priced.composition()),
                new SalesInvoice.Dispenser(pharmacist.getId(), pharmacist.getName(), pharmacist.getRegNo(), pharmacist.getCouncilState()),
                in.salesOrderId(), idempotencyKey, userId, clock.instant());
        for (NewLine l : priced.rows()) {
            draft.addTradeLine(Uuids.v7(), l.goods(), new SalesLine.Quantity(l.qty(), null), l.amounts(), l.terms());
        }
        priced.charges().forEach(draft::addCharge);
        invoices.saveAndFlush(draft);
        if (in.dispatch() != null && !in.dispatch().isEmpty()) {
            InvoiceDispatch dispatch = new InvoiceDispatch(draft);
            dispatch.change(dispatchDetails.check(tenantId, in.dispatch(), today), userId, clock.instant());
            dispatches.saveAndFlush(dispatch);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_INVOICE, id,
                (in.replacesDraftId() == null ? "Created a draft sales invoice" : "Changed a draft sales invoice")
                        + (party == null ? "" : " for " + party.getName())));
        return new SalesInvoiceCreatedResponse(id, 0, false);
    }

    /** The invoice as it would be posted now. {@code typing}: a quantity may still be 0 and the stock is not checked. */
    @Transactional(readOnly = true)
    Priced price(UUID tenantId, InvoiceDraft in, boolean typing) {
        var branch = branches.findByTenantIdAndId(tenantId, in.branchId()).orElseThrow(
                () -> bad("SALES_BRANCH_NOT_FOUND", "Choose one of your branches.", "branchId"));
        String saleType = typeOfSale(in);
        InvoiceReferenceRepository.BuyerFacts party = buyer(tenantId, in.partyId());
        BigDecimal tcsAmount = percentAmount(in.tcsAmount(), "tcsAmount");
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        // The firm's registration decides: a composition dealer or an unregistered firm collects no GST.
        SellerTax seller = sellerTax.ofBranch(tenantId, branch.getId());
        boolean composition = in.compositionScheme() || seller.composition();
        boolean billOfSupply = composition || !seller.chargesTax();
        List<NewLine> rows = new ArrayList<>();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        String branchState = branch.getStateCode();
        // The buyer's GSTIN state, else the state of their billing address: a buyer without a GSTIN in another state is still inter-state.
        String partyState = party == null ? branchState
                : customers.taxPlace(tenantId, party.getId()).map(CustomerLookup.TaxPlace::stateCode).orElse(branchState);
        boolean intra = partyState != null && partyState.equals(branchState);
        if (seller.composition() && partyState != null && branchState != null && !intra) {
            throw PosBillService.compositionInterState();
        }

        // The counter's rule (PosBillService): expired stock and the business's safety days before expiry never sell.
        LocalDate lastBlocked = today.minusDays(1).plusDays(settings.number("stock.expiry_block_days"));
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId,
                in.lines().stream().map(InvoiceDraft.Line::itemId).distinct().toList());
        Map<UUID, BigDecimal> taken = new HashMap<>(); // one batch may be on more than one line
        for (int i = 0; i < in.lines().size(); i++) {
            final int index = i;
            InvoiceDraft.Line inLine = in.lines().get(i);
            var item = references.findItem(tenantId, inLine.itemId(), today).orElseThrow(
                    () -> bad("SALES_ITEM_INVALID", "Choose an active medicine.", "lines[" + index + "].itemId"));
            var batch = references.findBatch(tenantId, branch.getId(), inLine.batchId()).orElseThrow(
                    () -> bad("SALES_BATCH_INVALID", "Choose a batch from this branch.", "lines[" + index + "].batchId"));
            if (!inLine.itemId().equals(batch.getItemId())) {
                throw bad("SALES_BATCH_INVALID", "Batch " + batch.getBatchNo() + " is not a batch of " + item.getName() + ".", "lines[" + i + "].batchId");
            }
            if (!"ACTIVE".equals(batch.getStatus())) {
                throw bad("SALES_BATCH_BLOCKED", "Batch " + batch.getBatchNo() + " is " + ("RECALLED".equals(batch.getStatus()) ? "recalled" : "blocked")
                        + ", so it can't be sold.", "lines[" + i + "].batchId");
            }
            ProhibitedStock.covering(listed, inLine.itemId(), batch.getBatchNo()).ifPresent(e -> {
                throw bad("INVENTORY_ITEM_PROHIBITED", item.getName() + " " + e.reason() + ", so it can't be sold.", "lines[" + index + "].batchId");
            });
            if (batch.getMrp() == null) {
                throw bad("SALES_MRP_MISSING", "Set the MRP on this batch before billing.", "lines[" + i + "].batchId");
            }
            if (batch.getExpiryDate().isBefore(today)) {
                throw bad("SALES_BATCH_EXPIRED", "Batch " + batch.getBatchNo() + " has expired.", "lines[" + i + "].batchId");
            }
            if (!batch.getExpiryDate().isAfter(lastBlocked)) {
                throw bad("SALES_BATCH_EXPIRED", "Batch " + batch.getBatchNo() + " expires on " + batch.getExpiryDate()
                        + ", too soon to sell under your expiry setting.", "lines[" + i + "].batchId");
            }
            BigDecimal qty = decimal(inLine.qty(), QTY, "Enter quantity with up to 3 decimals.", "lines[" + i + "].qty");
            if (qty.signum() <= 0 && !typing) throw bad("SALES_QTY_INVALID", "Quantity must be greater than zero.", "lines[" + i + "].qty");
            BigDecimal free = inLine.freeQty() == null || inLine.freeQty().isBlank() ? BigDecimal.ZERO
                    : decimal(inLine.freeQty(), QTY, "Enter the free quantity with up to 3 decimals.", "lines[" + i + "].freeQty");
            if (!typing && batch.getStock().compareTo(taken.merge(batch.getId(), qty.add(free), BigDecimal::add)) < 0) throw bad("INVENTORY_INSUFFICIENT_STOCK",
                    "Not enough stock is available for batch " + batch.getBatchNo() + ".", "lines[" + i + "].batchId");
            BigDecimal lineDiscountPct = inLine.discountPct() == null || inLine.discountPct().isBlank()
                    ? party == null ? BigDecimal.ZERO : nullToZero(party.getDiscountPct())
                    : percent(inLine.discountPct(), "lines[" + i + "].discountPct");
            BigDecimal cashPct = inLine.cashDiscountPct() == null || inLine.cashDiscountPct().isBlank()
                    ? nullToZero(party == null ? null : party.getCashDiscountPct())
                    : percent(inLine.cashDiscountPct(), "lines[" + i + "].cashDiscountPct");
            BigDecimal specialPct = inLine.specialDiscountPct() == null || inLine.specialDiscountPct().isBlank()
                    ? nullToZero(party == null ? null : party.getSpecialDiscountPct())
                    : percent(inLine.specialDiscountPct(), "lines[" + i + "].specialDiscountPct");
            BigDecimal gstRate = item.getGstRate();
            if (gstRate == null) {
                throw bad("SALES_TAX_RATE_MISSING", "There is no GST rate for " + item.getName() + ". Set its HSN code and rate first.", "lines[" + i + "].itemId");
            }
            // A bill of supply carries no tax, so nothing is added to a trade rate or taken out of the MRP.
            BigDecimal charged = billOfSupply ? BigDecimal.ZERO : gstRate;
            boolean wholesale = saleType.equals("WHOLESALE");
            BigDecimal rate = wholesale ? tradeRate(tenantId, in.partyId(), inLine, batch, charged) : batch.getMrp();
            if (wholesale && rate.multiply(charged.add(HUNDRED)).divide(HUNDRED, 4, RoundingMode.HALF_UP).subtract(batch.getMrp()).compareTo(MRP_SLACK) > 0) {
                throw bad("SALES_ABOVE_MRP", item.getName() + ", batch " + batch.getBatchNo() + ": the rate with GST is above the MRP. Correct the PTR or the price list first.", "lines[" + i + "].batchId");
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
            rows.add(new NewLine(i, mapper.toGoods(item, batch), qty,
                    new SalesLine.Amounts(rate, lineDiscountPct, lineDiscount, BigDecimal.ZERO, BigDecimal.ZERO, charged, BigDecimal.ZERO,
                            lineTaxable, lineCgst, lineSgst, lineIgst, BigDecimal.ZERO, lineTotal),
                    new SalesLine.Terms(BigDecimal.ZERO, cashPct, specialPct, inLine.replacement(), inLine.orderLineId(), inLine.orderFree())));
            // Free goods are a line of their own at 100% discount, as an order's are, so stock, returns and reports count them alike.
            if (free.signum() > 0) {
                GstCalculator.LineResult given = GstCalculator.line(
                        new GstCalculator.LineInput(rate, free, HUNDRED, null, charged, BigDecimal.ZERO, BigDecimal.ZERO),
                        wholesale ? GstCalculator.PriceMode.EXCLUSIVE : GstCalculator.PriceMode.MRP_INCLUSIVE, intra, GstCalculator.SplitRounding.CGST_FIRST);
                BigDecimal worth = given.gross().setScale(4, RoundingMode.HALF_UP);
                gross = gross.add(worth);
                discount = discount.add(worth);
                rows.add(new NewLine(i, mapper.toGoods(item, batch), free,
                        new SalesLine.Amounts(rate, HUNDRED, worth, BigDecimal.ZERO, BigDecimal.ZERO, charged, BigDecimal.ZERO, BigDecimal.ZERO,
                                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                        new SalesLine.Terms(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, inLine.replacement(), null, false)));
            }
        }
        // DOC-06: additional charges, taxed as the setting says, part of the posted totals and posted to their own ledger.
        List<InvoiceCharge.Billed> chargeRows = new ArrayList<>();
        BigDecimal chargesTotal = BigDecimal.ZERO;
        BigDecimal chargesGstTotal = BigDecimal.ZERO;
        if (in.charges() != null && !in.charges().isEmpty()) {
            Set<String> kinds = lookups.options("invoice_charge_kind").stream().map(LookupLists.LookupItem::code).collect(Collectors.toSet());
            BigDecimal gstRate = BigDecimal.ZERO;
            if (!billOfSupply && "HIGHEST_LINE_RATE".equals(settings.option("billing.charges_gst"))) {
                gstRate = rows.stream().map(l -> l.amounts().gstRate()).max(BigDecimal::compareTo).orElse(BigDecimal.ZERO);
            }
            Set<String> seenKinds = new HashSet<>();
            for (int i = 0; i < in.charges().size(); i++) {
                InvoiceDraft.Charge c = in.charges().get(i);
                String kind = c.kind() == null ? "" : c.kind().trim().toUpperCase(Locale.ROOT);
                if (!kinds.contains(kind) || !seenKinds.add(kind)) {
                    throw bad("SALES_CHARGE_KIND_INVALID", "Choose each kind of charge once, from the list.", "charges[" + i + "].kind");
                }
                BigDecimal amount = decimal(c.amount(), PERCENT_AMOUNT, "Enter the charge with up to 2 decimals.", "charges[" + i + "].amount").setScale(4, RoundingMode.HALF_UP);
                if (amount.signum() <= 0 || amount.compareTo(new BigDecimal("9999999999")) > 0) {
                    throw bad("SALES_CHARGE_AMOUNT_INVALID", "A charge must be above 0.", "charges[" + i + "].amount");
                }
                BigDecimal gst = amount.multiply(gstRate).divide(HUNDRED, 2, RoundingMode.HALF_UP).setScale(4, RoundingMode.HALF_UP);
                chargeRows.add(new InvoiceCharge.Billed(kind, amount, gstRate, gst));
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
        return new Priced(today, partyState, intra, billOfSupply, composition, rows, chargeRows, chargesTotal, chargesGstTotal,
                new SalesInvoice.Totals(gross, discount, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, taxable, cgst, sgst, igst,
                        BigDecimal.ZERO, roundOff, net, BigDecimal.ZERO, BigDecimal.ZERO));
    }

    private static String typeOfSale(InvoiceDraft in) {
        String saleType = in.saleType() == null ? "RETAIL" : in.saleType().trim().toUpperCase(Locale.ROOT);
        if (!saleType.equals("RETAIL") && !saleType.equals("WHOLESALE")) {
            throw bad("SALES_SALE_TYPE_INVALID", "Choose retail or wholesale.", "saleType");
        }
        return saleType;
    }

    private InvoiceReferenceRepository.BuyerFacts buyer(UUID tenantId, UUID partyId) {
        return partyId == null ? null : references.findBuyer(tenantId, partyId).orElseThrow(
                () -> bad("SALES_CUSTOMER_NOT_FOUND", "Choose one of your active customers or retailers.", "partyId"));
    }

    /** Removes the draft a new one replaces. Null unless it already held a number. */
    private KeptNumber takeOver(UUID tenantId, UUID draftId) {
        SalesInvoice old = openDraft(tenantId, draftId);
        KeptNumber kept = old.isNumbered() ? new KeptNumber(old.getBranchId(), old.getFyId(), old.getDocNo()) : null;
        remove(tenantId, draftId);
        return kept;
    }

    private SalesInvoice openDraft(UUID tenantId, UUID id) {
        return invoices.findForUpdate(tenantId, id).filter(i -> i.getStatus() == SalesInvoiceStatus.DRAFT && i.getSalesOrderId() == null)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.CONFLICT, "SALES_DRAFT_GONE",
                        "This draft was changed, posted or removed by someone else. Open it again from Sales invoices."));
    }

    private void remove(UUID tenantId, UUID id) {
        invoices.deleteDraftParts(tenantId, id);
        invoices.deleteDraft(tenantId, id);
    }

    /** Throws a draft away. One that already holds a number is kept: removing it would leave a gap in the series. */
    @Transactional
    public void discard(UUID id) {
        permissions.require(CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoice draft = openDraft(tenantId, id);
        if (draft.isNumbered()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DRAFT_NUMBERED",
                    "This draft already holds the number " + draft.getDocNo() + ", so it can't be removed. Open it and post it instead.");
        }
        String buyer = draft.getCustomerName();
        remove(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.SALES_INVOICE, id,
                "Removed a draft sales invoice" + (buyer == null ? "" : " for " + buyer)));
    }

    /** POS-06: this page takes no prescription, so a retail sale of a medicine that needs one is refused; it is billed at the counter. */
    private void requirePrescription(String saleType, UUID branchId, List<UUID> itemIds) {
        if ("RETAIL".equals(saleType)) {
            prescriptions.enforce(branchId, itemIds.stream().filter(Objects::nonNull).distinct().toList(), null);
        }
    }

    /**
     * The wholesale rate before GST: what the order agreed, else the customer's price list or its margin rule (PRC-02, PRC-03), else
     * the batch's PTR, else the MRP without its GST, so a retailer is never billed above the MRP.
     */
    private BigDecimal tradeRate(UUID tenantId, UUID partyId, InvoiceDraft.Line line, InvoiceReferenceRepository.BatchFacts batch, BigDecimal gstRate) {
        if (line.agreedRate() != null) {
            return line.agreedRate();
        }
        if (partyId != null) {
            String listed = distributorRates.resolve(tenantId, partyId, line.itemId()).rate();
            if (listed != null) {
                return new BigDecimal(listed);
            }
        }
        return batch.getPtr() != null && batch.getPtr().signum() > 0 ? batch.getPtr()
                : batch.getMrp().multiply(HUNDRED).divide(gstRate.add(HUNDRED), 4, RoundingMode.HALF_UP);
    }

    /**
     * PTY-04: when the tenant turns on {@code sales.block_expired_retailer_licence} (off by default, confidence C in RESEARCHED_ANSWERS.md), a sale to a retailer needs a drug
     * licence that has not ended; a retailer with none on file is refused too. Customers (walk-in patients) are not checked.
     */
    private void requireValidRetailerLicence(UUID tenantId, UUID partyId, String field) {
        if (!settings.flag("sales.block_expired_retailer_licence")) {
            return;
        }
        var state = references.findRetailerLicence(tenantId, partyId).orElse(null);
        if (state == null || !state.getRetailer()) {
            return;
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (state.getValidTo() == null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_RETAILER_LICENCE_MISSING", "This retailer has no drug licence on file. Add it on the retailer's page before selling.").setProperty("field", field);
        }
        if (state.getValidTo().isBefore(today)) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_RETAILER_LICENCE_EXPIRED", "This retailer's drug licence ended on " + state.getValidTo() + ". Renew it on the retailer's page before selling.").setProperty("field", field);
        }
    }

    /** Posts a draft and consumes exactly the invoice quantity from each batch. */
    @Transactional
    public SalesInvoiceDetailResponse post(UUID id, long version) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        SalesInvoice invoice = invoices.findForUpdate(tenantId, id).filter(i -> i.getStatus() == SalesInvoiceStatus.DRAFT).orElseThrow(
                () -> bad("SALES_INVOICE_STATUS_CONFLICT", "Only a draft invoice can be posted.", null));
        UUID partyId = invoice.getPartyId();
        // PTY-04: the retailer's drug licence may have run out since the draft was made.
        if (partyId != null) {
            requireValidRetailerLicence(tenantId, partyId, null);
        }
        // The schedule rule may have been confirmed since the draft was made (POS-06).
        requirePrescription(invoice.getSaleType().name(), invoice.getBranchId(), invoice.getLines().stream().map(l -> l.getGoods().itemId()).toList());
        // PTY-07 / PTY-34: an invoice left on the customer's account passes the credit rules before anything is written.
        if (tenders.onAccount(tenantId, partyId, invoice.getPaymentModeLabel())) {
            CreditGate.Decision decision = credit.enforce(tenantId, partyId, dues.of(tenantId, partyId).outstanding(), BigDecimal.ZERO,
                    invoice.getTotals().grandTotal(), id);
            if (!decision.allowed()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CREDIT_LIMIT_EXCEEDED",
                        decision.refusal(invoice.getCustomerName()) + " Ask a manager for an override.").setProperty("field", "paymentMode");
            }
        }
        if (invoice.getVersion() != version) {
            throw bad("COMMON_VERSION_CONFLICT", "This invoice changed. Reload it and try again.", null);
        }
        if (!invoice.isNumbered()) {
            LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
            var fy = years.forBranchOn(invoice.getBranchId(), today).orElseThrow(
                    () -> bad("SALES_NO_FINANCIAL_YEAR", "There is no financial year for today's date.", null));
            invoice.number(numbers.next(invoice.getBranchId(), "INV", fy.id(), null).number(), fy.id(), today);
        }
        invoice.post(userId, clock.instant());
        invoices.flush(); // stock, dues and the ledger read it next
        List<StockIssues.IssueLine> issueLines = new ArrayList<>();
        for (SalesLine line : invoice.getLines()) {
            if (line.getGoods().batchId() == null) {
                throw bad("SALES_BATCH_INVALID", "A posted invoice line needs a batch.", null);
            }
            issueLines.add(new StockIssues.IssueLine(line.getId(), line.getGoods().batchId(), line.getQuantity().qty()));
        }
        stockIssues.issue(tenantId, invoice.getBranchId(), id, issueLines, userId);
        // DOC-07: the buyer, salesman, due date and dues the paper shows are kept as they are at this moment.
        if (invoice.getSaleType() == SaleType.WHOLESALE && partyId != null) {
            invoice.keep(tradeFacts.now(tenantId, partyId, invoice.getDocDate()));
            invoices.flush();
        }
        events.publishEvent(new SalePosted(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.POST, AuditEntity.SALES_INVOICE, id,
                "Posted sales invoice " + invoice.getDocNo()));
        return get(id);
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(ErrorKind.INVALID, code, message);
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

    private static BigDecimal decimal(String value, Pattern pattern,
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
    public SalesInvoicePageResponse list(SalesInvoiceFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesInvoiceRules.normaliseSearch(f.q());
        if (SalesInvoiceRules.searchTooShort(search)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SEARCH_TOO_SHORT",
                    "Type at least " + SalesInvoiceRules.MIN_SEARCH + " letters to search.").setProperty("field", "q");
        }
        StatusFilter status = f.status() == null || f.status().isBlank() ? StatusFilter.ALL
                : StatusFilter.parse(f.status()).orElseThrow(() -> new MarunthagamException(ErrorKind.INVALID,
                        "SALES_STATUS_INVALID", "Status must be one of " + Arrays.stream(StatusFilter.values())
                                .map(Enum::name).collect(Collectors.joining(", ")) + ".")
                        .setProperty("field", "status"));
        if (!SalesInvoiceRules.rangeValid(f.from(), f.to(), properties.invoiceMaxRangeDays())) {
            String message = f.from().isAfter(f.to()) ? "The 'from' date can't be after the 'to' date."
                    : "Pick a period of at most " + properties.invoiceMaxRangeDays() + " days.";
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DATE_RANGE_INVALID", message)
                    .setProperty("field", "from");
        }
        if (f.branchId() != null && branches.findByTenantIdAndId(tenantId, f.branchId()).isEmpty()) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        if (f.partyId() != null && !references.existsCustomer(tenantId, f.partyId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CUSTOMER_NOT_FOUND", "This customer doesn't exist.");
        }
        String statusIs = status == StatusFilter.ALL ? "" : status.name();
        String type = saleType(f.saleType());
        UUID party = f.partyId() == null ? NOBODY : f.partyId();
        UUID branch = f.branchId() == null ? NOBODY : f.branchId();
        String pattern = search == null ? "%" : SearchText.contains(search);
        LocalDate from = f.from() == null ? FIRST_DAY : f.from();
        LocalDate to = f.to() == null ? LAST_DAY : f.to();
        var sum = reads.sum(tenantId, statusIs, type, f.partyId() == null, party, f.branchId() == null, branch, pattern, from, to, f.onCredit());
        long total = sum.getInvoiceCount();
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<SalesInvoiceSummaryResponse> rows = offset >= total ? List.of()
                : reads.findPage(tenantId, statusIs, type, f.partyId() == null, party, f.branchId() == null, branch, pattern, from, to, f.onCredit(), offset, size)
                        .stream().map(mapper::toSummary).toList();
        return new SalesInvoicePageResponse(rows, page, size, total, (int) ((total + size - 1) / size), mapper.toTotals(sum), actions());
    }

    /** "" for both. */
    private static String saleType(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String type = value.trim().toUpperCase(Locale.ROOT);
        if (!type.equals("RETAIL") && !type.equals("WHOLESALE")) {
            throw bad("SALES_TYPE_INVALID", "Sale type must be RETAIL or WHOLESALE.", "saleType");
        }
        return type;
    }

    /** One invoice with its lines. A draft, an unknown id and another tenant's id are all the same 404. */
    @Transactional(readOnly = true)
    public SalesInvoiceDetailResponse get(UUID id) {
        permissions.require(VIEW);
        return load(id);
    }

    /** The invoice as the details page shows it, without a permission check: the caller (details, print) checks its own. */
    SalesInvoiceDetailResponse load(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesInvoice invoice = invoices.findByTenantIdAndIdAndStatusNot(tenantId, id, SalesInvoiceStatus.DRAFT)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        boolean posted = invoice.getStatus() == SalesInvoiceStatus.POSTED;
        List<SalesInvoiceDetailActionResponse> actions = Arrays.stream(InvoiceAction.values())
                .map(k -> new SalesInvoiceDetailActionResponse(k, available(k, posted, invoice.getPartyId() != null), k.reason())).toList();
        return mapper.toDetail(invoice, reads.findNames(tenantId, id), actions);
    }

    /** Sharing needs someone to send to; cancelling is a sales return, so only what was posted can be. */
    private static boolean available(InvoiceAction key, boolean posted, boolean named) {
        return switch (key) {
            case REPRINT, CANCEL -> posted;
            case SHARE_WHATSAPP, SHARE_SMS -> posted && named;
        };
    }

    private static List<SalesInvoiceActionResponse> actions() {
        return Arrays.stream(InvoiceListAction.values())
                .map(k -> new SalesInvoiceActionResponse(k, k == InvoiceListAction.REPRINT, k.reason())).toList();
    }
}
