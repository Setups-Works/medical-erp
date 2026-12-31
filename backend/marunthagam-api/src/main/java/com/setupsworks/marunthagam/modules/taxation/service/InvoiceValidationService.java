package com.setupsworks.marunthagam.modules.taxation.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.HsnUse;
import com.setupsworks.marunthagam.modules.party.api.PartyGstinFacts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.InvoiceFacts;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Issue;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.RateBook;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.RateRow;
import com.setupsworks.marunthagam.modules.taxation.domain.InvoiceGstCheck.Result;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckDetailResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckPageResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceCheckSummaryResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.InvoiceIssueResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.ItemWithoutHsnResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.LineCheckResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.MastersCheckResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.PartyIssueResponse;
import com.setupsworks.marunthagam.modules.taxation.dto.response.UnratedHsnResponse;
import com.setupsworks.marunthagam.modules.taxation.repository.HsnTaxRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invoice validation (/gst/validation, GST-11): GST field checks of the tenant's purchase invoices and the masters they
 * depend on. Read-only, so nothing is audited. The controller checks the permission. Sales invoices join when the
 * sales module has them. The checks themselves are {@link InvoiceGstCheck}.
 */
@Service
public class InvoiceValidationService {

    /** Statuses the filter accepts; with none chosen, drafts and posted invoices (a reversed one no longer counts). */
    static final List<String> STATUSES = List.of("DRAFT", "POSTED", "REVERSED");
    static final List<String> DEFAULT_STATUSES = List.of("DRAFT", "POSTED");
    static final List<String> OUTCOMES = List.of("ERRORS", "WARNINGS", "CLEAN");
    /** Longest date range one check covers (a technical bound so one request stays quick). */
    static final int MAX_RANGE_DAYS = 366;
    /** Most invoices one check covers; above it the user narrows the dates. */
    static final int MAX_INVOICES = 2000;
    static final int MAX_PARTIES = 5000;
    static final int ITEMS_WITHOUT_HSN_SHOWN = 100;

    private final PurchaseGstFacts purchases;
    private final CatalogFacade catalog;
    private final PartyGstinFacts parties;
    private final HsnTaxRepository codes;
    private final Clock clock;

    InvoiceValidationService(PurchaseGstFacts purchases, CatalogFacade catalog, PartyGstinFacts parties,
            HsnTaxRepository codes, Clock clock) {
        this.purchases = purchases;
        this.catalog = catalog;
        this.parties = parties;
        this.codes = codes;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public InvoiceCheckPageResponse invoices(LocalDate from, LocalDate to, String status, UUID branchId, String outcome,
            int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        range(from, to);
        List<String> statuses = status == null || status.isBlank() ? DEFAULT_STATUSES
                : List.of(choice("status", status, STATUSES, "TAX_VALIDATION_STATUS_INVALID",
                        "Choose draft, posted or reversed."));
        String wanted = outcome == null || outcome.isBlank() ? null
                : choice("outcome", outcome, OUTCOMES, "TAX_VALIDATION_OUTCOME_INVALID",
                        "Choose errors, warnings or clean.");
        if (purchases.count(tenantId, from, to, statuses, branchId) > MAX_INVOICES) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_VALIDATION_TOO_MANY", "More than " + MAX_INVOICES
                    + " invoices in these dates. Choose a shorter range or one branch.").setProperty("field", "from");
        }
        List<InvoiceFacts> facts = purchases.invoices(tenantId, from, to, statuses, branchId, MAX_INVOICES);
        RateBook book = rateBook(tenantId, facts);
        List<InvoiceCheckResponse> all = new ArrayList<>();
        long errors = 0;
        long warningsOnly = 0;
        for (InvoiceFacts f : facts) {
            InvoiceCheckResponse c = view(f, InvoiceGstCheck.check(input(f), book));
            all.add(c);
            if (c.errorCount() > 0) {
                errors++;
            } else if (c.warningCount() > 0) {
                warningsOnly++;
            }
        }
        // Problems first (most errors, then warnings), then newest; the filter keeps one outcome only.
        List<InvoiceCheckResponse> shown = all.stream().filter(c -> wanted == null || outcome(c).equals(wanted))
                .sorted((a, b) -> a.errorCount() != b.errorCount() ? Long.compare(b.errorCount(), a.errorCount())
                        : a.warningCount() != b.warningCount() ? Long.compare(b.warningCount(), a.warningCount())
                                : b.docDate().compareTo(a.docDate()) != 0 ? b.docDate().compareTo(a.docDate())
                                        : b.docNo().compareTo(a.docNo()))
                .toList();
        int start = (int) Math.min((long) page * size, shown.size());
        int end = Math.min(start + size, shown.size());
        int totalPages = (shown.size() + size - 1) / size;
        InvoiceCheckSummaryResponse summary = new InvoiceCheckSummaryResponse(all.size(), errors, warningsOnly, all.size() - errors - warningsOnly);
        return new InvoiceCheckPageResponse(shown.subList(start, end), page, size, shown.size(), totalPages, summary);
    }

    @Transactional(readOnly = true)
    public InvoiceCheckDetailResponse invoice(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceFacts f = purchases.invoice(tenantId, id).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "TAX_VALIDATION_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        Result r = InvoiceGstCheck.check(input(f), rateBook(tenantId, List.of(f)));
        List<LineCheckResponse> lines = new ArrayList<>();
        for (int i = 0; i < f.lines().size(); i++) {
            PurchaseGstFacts.LineFacts l = f.lines().get(i);
            InvoiceGstCheck.ExpectedRate e = r.lines().get(i).expected();
            lines.add(new LineCheckResponse(l.lineNo(), l.itemId(), l.itemName(), l.hsn(), money(l.taxable()),
                    TaxRules.show(l.gstRate()), e == null ? null : TaxRules.show(e.rate()), e == null ? null : e.hsn(),
                    money(l.cgst()), money(l.sgst()), money(l.igst()), money(l.lineTotal())));
        }
        return new InvoiceCheckDetailResponse(view(f, r), money(f.cgstTotal()), money(f.sgstTotal()), money(f.igstTotal()),
                money(f.cessTotal()), money(f.roundOff()), lines);
    }

    @Transactional(readOnly = true)
    public MastersCheckResponse masters() {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock);
        List<HsnUse> inUse = catalog.hsnInUse();
        RateBook book = book(tenantId, inUse.stream().map(HsnUse::hsn).toList());
        List<UnratedHsnResponse> unrated = inUse.stream().filter(u -> book.find(u.hsn(), today).isEmpty())
                .map(u -> new UnratedHsnResponse(u.hsn(), u.itemCount())).toList();
        List<ItemWithoutHsnResponse> noHsn = catalog.itemsWithoutHsn(ITEMS_WITHOUT_HSN_SHOWN).stream()
                .map(i -> new ItemWithoutHsnResponse(i.id(), i.name())).toList();
        List<PartyIssueResponse> partyIssues = new ArrayList<>();
        for (PartyGstinFacts.PartyGstin p : parties.withGstin(tenantId, MAX_PARTIES)) {
            Optional<Issue> issue = InvoiceGstCheck.partyGstin(p.gstin(), p.stateCode());
            issue.ifPresent(i -> partyIssues.add(new PartyIssueResponse(p.id(), p.partyType(), p.code(), p.name(), p.gstin(),
                    p.stateCode(), i.code(), i.message())));
        }
        return new MastersCheckResponse(today, catalog.countItemsWithoutHsn(), noHsn, unrated, List.copyOf(partyIssues));
    }

    private RateBook rateBook(UUID tenantId, List<InvoiceFacts> facts) {
        return book(tenantId, facts.stream().flatMap(f -> f.lines().stream()).map(PurchaseGstFacts.LineFacts::hsn)
                .toList());
    }

    private RateBook book(UUID tenantId, Collection<String> hsns) {
        List<String> wanted = RateBook.candidates(hsns);
        List<RateRow> rows = wanted.isEmpty() ? List.of() : codes.findOfCodes(tenantId, wanted).stream()
                .map(h -> new RateRow(h.getHsn(), h.getTaxRate().getRate(), h.getTaxRate().getCess(), h.getValidFrom(),
                        h.getValidTo())).toList();
        return new RateBook(rows);
    }

    /** The supplier's invoice date decides which rate applies: it is the date the tax was charged on. */
    private static InvoiceGstCheck.Invoice input(InvoiceFacts f) {
        return new InvoiceGstCheck.Invoice(f.branchStateCode(), f.supplierGstin(), f.supplierStateCode(),
                f.supplierInvoiceDate(), f.taxableTotal(), f.cgstTotal(), f.sgstTotal(), f.igstTotal(), f.cessTotal(),
                f.roundOff(), f.grandTotal(),
                f.lines().stream().map(l -> new InvoiceGstCheck.Line(l.lineNo(), l.itemName(), l.hsn(), l.taxable(),
                        l.gstRate(), l.cgst(), l.sgst(), l.igst(), l.lineTotal())).toList());
    }

    private static InvoiceCheckResponse view(InvoiceFacts f, Result r) {
        BigDecimal tax = f.cgstTotal().add(f.sgstTotal()).add(f.igstTotal()).add(f.cessTotal());
        return new InvoiceCheckResponse(f.id(), f.docNo(), f.docDate(), f.supplierInvoiceNo(), f.supplierInvoiceDate(),
                f.status(), f.branchName(), f.supplierId(), f.supplierName(), f.supplierGstin(), r.supplyType(),
                f.lines().size(), money(f.taxableTotal()), money(tax), money(f.grandTotal()), r.errors(), r.warnings(),
                r.issues().stream().map(i -> new InvoiceIssueResponse(i.code(), i.severity(), i.lineNo(), i.message())).toList());
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String outcome(InvoiceCheckResponse c) {
        return c.errorCount() > 0 ? "ERRORS" : c.warningCount() > 0 ? "WARNINGS" : "CLEAN";
    }

    private static void range(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_VALIDATION_RANGE_INVALID",
                    "The end date can't be before the start date.").setProperty("field", "to");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAX_VALIDATION_RANGE_INVALID",
                    "Choose at most " + MAX_RANGE_DAYS + " days.").setProperty("field", "to");
        }
    }

    private static String choice(String field, String value, List<String> allowed, String code, String message) {
        String v = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(v)) {
            throw new MarunthagamException(ErrorKind.INVALID, code, message).setProperty("field", field);
        }
        return v;
    }
}
