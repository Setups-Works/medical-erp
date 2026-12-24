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
import com.setupsworks.marunthagam.modules.taxation.repository.HsnRateStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invoice validation (/gst/validation, GST-11): GST field checks of the tenant's purchase invoices and the masters they
 * depend on. Read-only, so nothing is audited. Needs {@code taxation.settings.manage}. Sales invoices join when the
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
    private final HsnRateStore hsnRates;
    private final PermissionChecker permissions;
    private final Clock clock;

    InvoiceValidationService(PurchaseGstFacts purchases, CatalogFacade catalog, PartyGstinFacts parties,
            HsnRateStore hsnRates, PermissionChecker permissions, Clock clock) {
        this.purchases = purchases;
        this.catalog = catalog;
        this.parties = parties;
        this.hsnRates = hsnRates;
        this.permissions = permissions;
        this.clock = clock;
    }

    public record IssueView(String code, String severity, Integer lineNo, String message) {
    }

    public record InvoiceCheck(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String status, String branchName, UUID supplierId, String supplierName,
            String supplierGstin, String supplyType, int lineCount, String taxableTotal, String taxTotal,
            String grandTotal, long errorCount, long warningCount, List<IssueView> issues) {
    }

    public record Summary(long checked, long withErrors, long warningsOnly, long clean) {
    }

    /** API_GUIDELINES.md page envelope plus the summary of every invoice in the range (not just this page). */
    public record InvoiceCheckPage(List<InvoiceCheck> items, int page, int size, long totalItems, int totalPages,
            Summary summary) {
    }

    /** {@code expectedRate} / {@code rateHsn}: what the HSN masters give on the supplier's invoice date (null if none). */
    public record LineCheck(int lineNo, UUID itemId, String itemName, String hsn, String taxable, String gstRate,
            String expectedRate, String rateHsn, String cgst, String sgst, String igst, String lineTotal) {
    }

    /** Money is a decimal string at 4 dp, as stored (API_GUIDELINES.md: never a JSON number). */
    public record InvoiceCheckDetail(InvoiceCheck invoice, String cgstTotal, String sgstTotal, String igstTotal,
            String cessTotal, String roundOff, List<LineCheck> lines) {
    }

    public record ItemWithoutHsn(UUID id, String name) {
    }

    public record UnratedHsn(String hsn, long itemCount) {
    }

    public record PartyIssue(UUID id, String partyType, String code, String name, String gstin, String stateCode,
            String issue, String message) {
    }

    public record MastersCheck(LocalDate checkedOn, long itemsWithoutHsnCount, List<ItemWithoutHsn> itemsWithoutHsn,
            List<UnratedHsn> unratedHsns, List<PartyIssue> partyIssues) {
    }

    @Transactional(readOnly = true)
    public InvoiceCheckPage invoices(LocalDate from, LocalDate to, String status, UUID branchId, String outcome,
            int page, int size) {
        permissions.require(TaxRateService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        range(from, to);
        List<String> statuses = status == null || status.isBlank() ? DEFAULT_STATUSES
                : List.of(choice("status", status, STATUSES, "TAX_VALIDATION_STATUS_INVALID",
                        "Choose draft, posted or reversed."));
        String wanted = outcome == null || outcome.isBlank() ? null
                : choice("outcome", outcome, OUTCOMES, "TAX_VALIDATION_OUTCOME_INVALID",
                        "Choose errors, warnings or clean.");
        if (purchases.count(tenantId, from, to, statuses, branchId) > MAX_INVOICES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_VALIDATION_TOO_MANY", "More than " + MAX_INVOICES
                    + " invoices in these dates. Choose a shorter range or one branch.").setProperty("field", "from");
        }
        List<InvoiceFacts> facts = purchases.invoices(tenantId, from, to, statuses, branchId, MAX_INVOICES);
        RateBook book = rateBook(tenantId, facts);
        List<InvoiceCheck> all = new ArrayList<>();
        long errors = 0;
        long warningsOnly = 0;
        for (InvoiceFacts f : facts) {
            InvoiceCheck c = view(f, InvoiceGstCheck.check(input(f), book));
            all.add(c);
            if (c.errorCount() > 0) {
                errors++;
            } else if (c.warningCount() > 0) {
                warningsOnly++;
            }
        }
        // Problems first (most errors, then warnings), then newest; the filter keeps one outcome only.
        List<InvoiceCheck> shown = all.stream().filter(c -> wanted == null || outcome(c).equals(wanted))
                .sorted((a, b) -> a.errorCount() != b.errorCount() ? Long.compare(b.errorCount(), a.errorCount())
                        : a.warningCount() != b.warningCount() ? Long.compare(b.warningCount(), a.warningCount())
                                : b.docDate().compareTo(a.docDate()) != 0 ? b.docDate().compareTo(a.docDate())
                                        : b.docNo().compareTo(a.docNo()))
                .toList();
        int start = (int) Math.min((long) page * size, shown.size());
        int end = Math.min(start + size, shown.size());
        int totalPages = (shown.size() + size - 1) / size;
        Summary summary = new Summary(all.size(), errors, warningsOnly, all.size() - errors - warningsOnly);
        return new InvoiceCheckPage(shown.subList(start, end), page, size, shown.size(), totalPages, summary);
    }

    @Transactional(readOnly = true)
    public InvoiceCheckDetail invoice(UUID id) {
        permissions.require(TaxRateService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        InvoiceFacts f = purchases.invoice(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TAX_VALIDATION_INVOICE_NOT_FOUND", "This invoice doesn't exist."));
        Result r = InvoiceGstCheck.check(input(f), rateBook(tenantId, List.of(f)));
        List<LineCheck> lines = new ArrayList<>();
        for (int i = 0; i < f.lines().size(); i++) {
            PurchaseGstFacts.LineFacts l = f.lines().get(i);
            InvoiceGstCheck.ExpectedRate e = r.lines().get(i).expected();
            lines.add(new LineCheck(l.lineNo(), l.itemId(), l.itemName(), l.hsn(), money(l.taxable()),
                    TaxRules.show(l.gstRate()), e == null ? null : TaxRules.show(e.rate()), e == null ? null : e.hsn(),
                    money(l.cgst()), money(l.sgst()), money(l.igst()), money(l.lineTotal())));
        }
        return new InvoiceCheckDetail(view(f, r), money(f.cgstTotal()), money(f.sgstTotal()), money(f.igstTotal()),
                money(f.cessTotal()), money(f.roundOff()), lines);
    }

    @Transactional(readOnly = true)
    public MastersCheck masters() {
        permissions.require(TaxRateService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock);
        List<HsnUse> inUse = catalog.hsnInUse();
        RateBook book = book(tenantId, inUse.stream().map(HsnUse::hsn).toList());
        List<UnratedHsn> unrated = inUse.stream().filter(u -> book.find(u.hsn(), today).isEmpty())
                .map(u -> new UnratedHsn(u.hsn(), u.itemCount())).toList();
        List<ItemWithoutHsn> noHsn = catalog.itemsWithoutHsn(ITEMS_WITHOUT_HSN_SHOWN).stream()
                .map(i -> new ItemWithoutHsn(i.id(), i.name())).toList();
        List<PartyIssue> partyIssues = new ArrayList<>();
        for (PartyGstinFacts.PartyGstin p : parties.withGstin(tenantId, MAX_PARTIES)) {
            Optional<Issue> issue = InvoiceGstCheck.partyGstin(p.gstin(), p.stateCode());
            issue.ifPresent(i -> partyIssues.add(new PartyIssue(p.id(), p.partyType(), p.code(), p.name(), p.gstin(),
                    p.stateCode(), i.code(), i.message())));
        }
        return new MastersCheck(today, catalog.countItemsWithoutHsn(), noHsn, unrated, List.copyOf(partyIssues));
    }

    private RateBook rateBook(UUID tenantId, List<InvoiceFacts> facts) {
        return book(tenantId, facts.stream().flatMap(f -> f.lines().stream()).map(PurchaseGstFacts.LineFacts::hsn)
                .toList());
    }

    private RateBook book(UUID tenantId, Collection<String> hsns) {
        List<RateRow> rows = hsnRates.forHsns(tenantId, RateBook.candidates(hsns)).stream()
                .map(r -> new RateRow(r.hsn(), r.rate(), r.cess(), r.validFrom(), r.validTo())).toList();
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

    private static InvoiceCheck view(InvoiceFacts f, Result r) {
        BigDecimal tax = f.cgstTotal().add(f.sgstTotal()).add(f.igstTotal()).add(f.cessTotal());
        return new InvoiceCheck(f.id(), f.docNo(), f.docDate(), f.supplierInvoiceNo(), f.supplierInvoiceDate(),
                f.status(), f.branchName(), f.supplierId(), f.supplierName(), f.supplierGstin(), r.supplyType(),
                f.lines().size(), money(f.taxableTotal()), money(tax), money(f.grandTotal()), r.errors(), r.warnings(),
                r.issues().stream().map(i -> new IssueView(i.code(), i.severity(), i.lineNo(), i.message())).toList());
    }

    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String outcome(InvoiceCheck c) {
        return c.errorCount() > 0 ? "ERRORS" : c.warningCount() > 0 ? "WARNINGS" : "CLEAN";
    }

    private static void range(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_VALIDATION_RANGE_INVALID",
                    "The end date can't be before the start date.").setProperty("field", "to");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_RANGE_DAYS) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAX_VALIDATION_RANGE_INVALID",
                    "Choose at most " + MAX_RANGE_DAYS + " days.").setProperty("field", "to");
        }
    }

    private static String choice(String field, String value, List<String> allowed, String code, String message) {
        String v = value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(v)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
        }
        return v;
    }
}
