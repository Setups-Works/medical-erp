package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.CreditRules;
import com.setupsworks.marunthagam.common.money.CreditRules.Status;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.CustomerLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.OpenItem;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers;
import com.setupsworks.marunthagam.modules.party.api.CreditCustomers.LiveOverride;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource.LedgerCreditNote;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource;
import com.setupsworks.marunthagam.modules.sales.api.SalesLedgerSource.LedgerInvoice;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer credit limit list (PTY-07, /wholesale/credit): every active customer and retailer with their credit limit,
 * credit days, what they owe now, the credit left, how much of the limit is used, how old their oldest open invoice is
 * and what is overdue, with a status. Needs {@code party.outstanding.view}. Reads the same posted documents as the
 * customer ledger and outstanding pages and settles them the same way (credit notes and a Cr opening balance clear the
 * oldest invoices first), so the outstanding here equals the ledger's closing balance of today.
 * <p>
 * Set-based: one query for the customers, one for all their invoices and one for all their credit notes, whatever the
 * page size; the figures, the status filter and the sort are worked out in memory over the matching customers (a
 * business has hundreds to a few thousand), then one page is cut. The limit and credit days used are the effective ones
 * (the customer's own, else their customer group's; PTY-12). Rules (mine, Prakalya to confirm): outstanding =
 * the ledger balance as of today, never below 0 (a customer we owe shows 0); available credit = limit - outstanding
 * (negative when over); overdue and the oldest-invoice age only count open invoices, and overdue only where the
 * customer has credit days; held and ordered (unposted) bills are not counted, because held bills work out no price or
 * tax and there are no orders yet; merged and inactive customers are not listed; receipts are taken off
 * (CustomerReceiptDocs).
 */
@Service
public class CreditListService {

    public static final String VIEW = SupplierOutstandingService.VIEW;
    private static final int MAX_SEARCH = 100;

    private final CreditCustomers customers;
    private final SalesLedgerSource invoices;
    private final CreditNoteLedgerSource creditNotes;
    private final PartyAdjustmentDocs adjustments;
    private final CustomerReceiptDocs receipts;
    private final PermissionChecker permissions;
    private final SupplierLedgerProperties ledger;
    private final CreditListProperties properties;
    private final Clock clock;

    CreditListService(CreditCustomers customers, SalesLedgerSource invoices, CreditNoteLedgerSource creditNotes,
            PermissionChecker permissions, SupplierLedgerProperties ledger, CreditListProperties properties,
            Clock clock, PartyAdjustmentDocs adjustments, CustomerReceiptDocs receipts) {
        this.receipts = receipts;
        this.adjustments = adjustments;
        this.customers = customers;
        this.invoices = invoices;
        this.creditNotes = creditNotes;
        this.permissions = permissions;
        this.ledger = ledger;
        this.properties = properties;
        this.clock = clock;
    }

    /** The live override of a customer, if any. */
    @Schema(name = "CreditListOverride")
    public record ListOverride(UUID id, String amount, Instant validUntil, String reason) {
    }

    /**
     * Money is a decimal string with 4 places. {@code creditLimit}, {@code availableCredit} and {@code utilisationPct}
     * are null when there is no limit (utilisation also when the limit is 0). {@code oldestInvoiceAgeDays}: days since
     * the date of the oldest invoice still open, null when none is open. {@code version} is the If-Match of the next change.
     * {@code creditLimit} / {@code creditDays} are the EFFECTIVE terms (PTY-12): the customer's own, else their customer
     * group's, else none; {@code creditLimitSource} / {@code creditDaysSource} say OWN, GROUP or NONE, {@code groupName}
     * is the customer's group and {@code ownCreditLimit} / {@code ownCreditDays} are the customer's own stored values
     * (what a change edits; null = not set).
     */
    @Schema(name = "CreditListRow")
    public record CreditRow(UUID id, String code, String name, String type, String creditLimit, Integer creditDays,
            String outstanding, String availableCredit, String utilisationPct, Long oldestInvoiceAgeDays,
            String overdueAmount, String status, long version, ListOverride override, String ownCreditLimit,
            Integer ownCreditDays, String creditLimitSource, String creditDaysSource, String groupName, int openBills,
            Integer maxOpenBills, Integer maxBillAgeDays, Integer averagePaymentDays) {
    }

    @Schema(name = "CreditListSummary")
    public record Summary(long okCount, long nearLimitCount, long overLimitCount, long overdueCount, long noLimitCount) {
    }

    @Schema(name = "CreditListLimits")
    public record Limits(String maxLimit, int maxDays, int overrideMaxHours, String nearLimitPct) {
    }

    @Schema(name = "CreditListPage")
    public record CreditList(List<CreditRow> items, Summary summary, Limits limits, LocalDate asOf, List<String> notes,
            int page, int size, long totalItems, int totalPages) {
    }

    /** {@code buckets} are the open invoices by age as on the customer outstanding page (empty when nothing is open). */
    record Figures(CreditCustomers.Customer customer, BigDecimal outstanding, BigDecimal overdue,
            Long oldestAge, Status status, BigDecimal sortKey, List<SupplierLedgerMaths.Bucket> buckets, int openBills,
            Integer averagePaymentDays) {
    }

    /**
     * Every listed customer's figures as of today, set-based (one query each for customers, invoices, credit notes,
     * adjustments and receipts). No permission check: the Wholesale dashboard checks its own. The same numbers the
     * credit list rows show.
     */
    List<Figures> allFigures(UUID tenantId) {
        LocalDate asOf = SupplierBooks.resolveAsOf(null, clock);
        List<CreditCustomers.Customer> found = customers.search(tenantId, null);
        List<UUID> ids = found.stream().map(CreditCustomers.Customer::id).toList();
        Map<UUID, List<LedgerInvoice>> bills = invoices.postedInvoicesOf(tenantId, ids);
        Map<UUID, List<LedgerCreditNote>> notes = creditNotes.postedCreditNotesOf(tenantId, ids);
        Map<UUID, List<Doc>> extra = adjustments.forCustomers(tenantId, ids);
        Map<UUID, CustomerReceiptDocs.Receipts> paid = receipts.forCustomers(tenantId, ids);
        List<Figures> all = new ArrayList<>(found.size());
        for (CreditCustomers.Customer c : found) {
            all.add(figures(c, bills.getOrDefault(c.id(), List.of()), notes.getOrDefault(c.id(), List.of()),
                    extra.getOrDefault(c.id(), List.of()),
                    paid.getOrDefault(c.id(), CustomerReceiptDocs.Receipts.none()), asOf));
        }
        return all;
    }

    /** One customer's figures for the credit rules. No permission check: the caller checks its own. */
    java.util.Optional<Figures> figuresOf(UUID tenantId, UUID customerId) {
        return customers.find(tenantId, customerId).map(c -> {
            List<UUID> ids = List.of(c.id());
            return figures(c, invoices.postedInvoicesOf(tenantId, ids).getOrDefault(c.id(), List.of()),
                    creditNotes.postedCreditNotesOf(tenantId, ids).getOrDefault(c.id(), List.of()),
                    adjustments.forCustomers(tenantId, ids).getOrDefault(c.id(), List.of()),
                    receipts.forCustomers(tenantId, ids)
                            .getOrDefault(c.id(), CustomerReceiptDocs.Receipts.none()),
                    SupplierBooks.resolveAsOf(null, clock));
        });
    }

    @Transactional(readOnly = true)
    public CreditList list(String q, String statusText, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null || q.isBlank() ? null : q.trim();
        if (search != null && search.length() > MAX_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_CREDIT_SEARCH_INVALID",
                    "Search for up to " + MAX_SEARCH + " characters.");
        }
        Status filter = status(statusText);
        LocalDate asOf = SupplierBooks.resolveAsOf(null, clock);

        List<CreditCustomers.Customer> found = customers.search(tenantId, search);
        List<UUID> ids = found.stream().map(CreditCustomers.Customer::id).toList();
        Map<UUID, List<LedgerInvoice>> bills = invoices.postedInvoicesOf(tenantId, ids);
        Map<UUID, List<LedgerCreditNote>> notes = creditNotes.postedCreditNotesOf(tenantId, ids);
        // Contra vouchers (credits) and interest notes (debits) count like credit notes and invoices.
        Map<UUID, List<Doc>> extra = adjustments.forCustomers(tenantId, ids);
        Map<UUID, CustomerReceiptDocs.Receipts> paid = receipts.forCustomers(tenantId, ids);

        List<Figures> all = new ArrayList<>(found.size());
        for (CreditCustomers.Customer c : found) {
            all.add(figures(c, bills.getOrDefault(c.id(), List.of()), notes.getOrDefault(c.id(), List.of()),
                    extra.getOrDefault(c.id(), List.of()),
                    paid.getOrDefault(c.id(), CustomerReceiptDocs.Receipts.none()), asOf));
        }
        Map<Status, Long> counts = new EnumMap<>(Status.class);
        all.forEach(f -> counts.merge(f.status(), 1L, Long::sum));
        Summary summary = new Summary(counts.getOrDefault(Status.OK, 0L), counts.getOrDefault(Status.NEAR_LIMIT, 0L),
                counts.getOrDefault(Status.OVER_LIMIT, 0L), counts.getOrDefault(Status.OVERDUE, 0L),
                counts.getOrDefault(Status.NO_LIMIT, 0L));

        List<Figures> filtered = new ArrayList<>(all.stream().filter(f -> filter == null || f.status() == filter).toList());
        filtered.sort(Comparator.comparing(Figures::sortKey).reversed()
                .thenComparing(f -> f.customer().name().toLowerCase(Locale.ROOT)).thenComparing(f -> f.customer().id()));

        long total = filtered.size();
        long offset = (long) page * size;
        List<Figures> pageRows = offset >= total ? List.of()
                : filtered.subList((int) offset, (int) Math.min(total, offset + size));
        Map<UUID, LiveOverride> live = customers.activeOverrides(tenantId, pageRows.stream().map(f -> f.customer().id()).toList());
        List<CreditRow> items = pageRows.stream().map(f -> row(f, live.get(f.customer().id()))).toList();

        CreditCustomers.Limits limits = customers.limits();
        return new CreditList(items, summary, new Limits(limits.maxLimit().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
                limits.maxDays(), limits.overrideMaxHours(), properties.nearLimitPct().stripTrailingZeros().toPlainString()),
                asOf, notes(), page, size, total, (int) ((total + size - 1) / size));
    }

    private Figures figures(CreditCustomers.Customer c, List<LedgerInvoice> bills, List<LedgerCreditNote> credits,
            List<Doc> adjusted, CustomerReceiptDocs.Receipts received, LocalDate asOf) {
        List<Doc> docs = new ArrayList<>(bills.size() + credits.size());
        bills.forEach(i -> docs.add(new Doc(DocType.SALES_INVOICE, i.id(), i.docNo(), i.docDate(), i.branchId(),
                i.branchName(), i.amount())));
        credits.forEach(n -> docs.add(new Doc(DocType.CREDIT_NOTE, n.id(), n.docNo(), n.docDate(), n.branchId(),
                n.branchName(), n.amount())));
        docs.addAll(adjusted);
        docs.addAll(received.docs());
        docs.sort(CustomerLedgerMaths.ORDER);
        List<Doc> aged = docs.stream().filter(d -> !d.date().isAfter(asOf)).toList();
        BigDecimal opening = CustomerLedgerMaths.signedOpening(c.openingBalance(), c.openingSide());
        BigDecimal balance = opening.add(CustomerLedgerMaths.net(aged));
        BigDecimal outstanding = SupplierLedgerMaths.money(balance.signum() > 0 ? balance : BigDecimal.ZERO);

        BigDecimal overdue = SupplierLedgerMaths.money(BigDecimal.ZERO);
        Long oldestAge = null;
        int openBills = 0;
        java.util.Set<UUID> billIds = bills.stream().map(LedgerInvoice::id).collect(java.util.stream.Collectors.toSet());
        List<SupplierLedgerMaths.Bucket> buckets = List.of();
        if (!aged.isEmpty() || opening.signum() != 0) {
            java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> due =
                    d -> CustomerLedgerMaths.due(d.date(), c.creditDays());
            var settlement = CustomerLedgerMaths.settle(opening, aged, due, received.facts());
            LocalDate oldest = null;
            for (OpenItem i : settlement.items()) {
                if (i.doc() != null && i.open().signum() > 0 && billIds.contains(i.doc().id())) {
                    openBills++;
                }
                if (i.doc() != null && i.open().signum() > 0 && (oldest == null || i.doc().date().isBefore(oldest))) {
                    oldest = i.doc().date();
                }
            }
            oldestAge = oldest == null ? null : ChronoUnit.DAYS.between(oldest, asOf);
            var ageing = CustomerLedgerMaths.ageing(opening, aged, due, asOf, ledger.ageingBucketsDays(),
                    received.facts());
            buckets = ageing.buckets();
            if (c.creditDays() != null) {
                overdue = ageing.total().subtract(ageing.buckets().get(0).amount());
            }
        }
        Status status = CreditRules.status(c.creditLimit(), outstanding, overdue, properties.nearLimitPct());
        return new Figures(c, outstanding, overdue, oldestAge, status, CreditRules.sortKey(c.creditLimit(), outstanding), buckets,
                openBills, averagePaymentDays(bills, received));
    }

    /** Days from bill to receipt, weighted by amount. Money paid as the bill was made is not credit, so left out. */
    private static Integer averagePaymentDays(List<LedgerInvoice> bills, CustomerReceiptDocs.Receipts received) {
        Map<UUID, LedgerInvoice> byId = bills.stream()
                .collect(java.util.stream.Collectors.toMap(LedgerInvoice::id, i -> i));
        Map<UUID, Doc> docs = received.docs().stream().collect(java.util.stream.Collectors.toMap(Doc::id, d -> d));
        BigDecimal weighted = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        for (var fact : received.facts()) {
            Doc receipt = docs.get(fact.id());
            for (var allocation : fact.allocations().entrySet()) {
                LedgerInvoice bill = byId.get(allocation.getKey());
                if (bill == null || receipt == null || bill.docNo().equals(receipt.docNo())) {
                    continue;
                }
                long days = Math.max(0, ChronoUnit.DAYS.between(bill.docDate(), receipt.date()));
                weighted = weighted.add(allocation.getValue().multiply(BigDecimal.valueOf(days)));
                total = total.add(allocation.getValue());
            }
        }
        return total.signum() == 0 ? null : weighted.divide(total, 0, java.math.RoundingMode.HALF_UP).intValue();
    }

    private static CreditRow row(Figures f, LiveOverride o) {
        CreditCustomers.Customer c = f.customer();
        BigDecimal pct = CreditRules.utilisationPct(c.creditLimit(), f.outstanding());
        BigDecimal available = CreditRules.available(c.creditLimit(), f.outstanding());
        return new CreditRow(c.id(), c.code(), c.name(), c.type(),
                c.creditLimit() == null ? null : SupplierLedgerMaths.money(c.creditLimit()).toPlainString(),
                c.creditDays(), f.outstanding().toPlainString(), available == null ? null : available.toPlainString(),
                pct == null ? null : pct.toPlainString(), f.oldestAge(), f.overdue().toPlainString(), f.status().name(),
                c.version(), o == null ? null : new ListOverride(o.id(), SupplierLedgerMaths.money(o.amount()).toPlainString(),
                        o.validUntil(), o.reason()),
                c.ownCreditLimit() == null ? null : SupplierLedgerMaths.money(c.ownCreditLimit()).toPlainString(),
                c.ownCreditDays(), c.limitSource().name(), c.daysSource().name(), c.groupName(), f.openBills(),
                c.maxOpenBills(), c.maxBillAgeDays(), f.averagePaymentDays());
    }

    private static Status status(String text) {
        if (text == null || text.isBlank() || "ALL".equalsIgnoreCase(text.trim())) {
            return null;
        }
        try {
            return Status.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_CREDIT_STATUS_INVALID",
                    "Choose ALL, OK, NEAR_LIMIT, OVER_LIMIT, OVERDUE or NO_LIMIT.");
        }
    }

    private static List<String> notes() {
        return List.of(
                "Receipts and money paid when the bill was made are taken off.",
                "Held bills and orders are not counted here; confirming a sales order checks its own value.",
                "A credit bill is checked when it is posted; a manager's override lets one bill through.",
                "The limit and credit days are the customer's own, else their customer group's.");
    }
}
