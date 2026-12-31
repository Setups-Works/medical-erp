package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory.ItemFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Grouping;
import com.setupsworks.marunthagam.modules.sales.api.StaffPerformance;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales performance (/reports/sales-performance, ANX-03, WHS-09): customers, salesmen, medicines or suppliers in a period against the period of the same length just before it, each with a status (NEW,
 * GROWING, STEADY, DECLINING, DORMANT). Posted documents only, with GST, before returns; suppliers are measured by what was bought from them. The thresholds, default period and page sizes are the ones of
 * the customer-wise report ({@link CustomerSalesService.Properties}), so a customer never has two statuses. Each view needs the permission of the report its figures come from; no new permission.
 */
@Service
public class SalesPerformanceService {

    /** Rows read per period: well above a shop's medicine master sold in a period, so a cut is rare and is always said. */
    @ConfigurationProperties("meno.reporting.sales-performance")
    public record Properties(@DefaultValue("10000") int scanLimit) {
    }

    enum View {
        CUSTOMER(SalesRegisterReportService.VIEW, SalesRegisterReportService.EXPORT, "Customer", "Bills", "Sales"),
        SALESMAN("reporting.salesman.view", "reporting.salesman.export", "Salesman", "Bills", "Sales"),
        PRODUCT(SalesReportService.VIEW, "reporting.sales.export", "Medicine", "Bills", "Sales"),
        VENDOR(SupplierPurchaseService.VIEW, "reporting.purchase.export", "Supplier", "Invoices", "Purchases");

        final String view;
        final String export;
        final String nameHeader;
        final String documentsHeader;
        final String amountHeader;

        View(String view, String export, String nameHeader, String documentsHeader, String amountHeader) {
            this.view = view;
            this.export = export;
            this.nameHeader = nameHeader;
            this.documentsHeader = documentsHeader;
            this.amountHeader = amountHeader;
        }
    }

    /** {@code id} is the master record; empty for a name typed on the bill, which has no record. */
    @Schema(name = "SalesPerformanceRow")
    public record Row(String id, String code, String name, long documents, String amount, String previousAmount, String changeAmount, String changePct, String sharePct, String averageDocument, String status) {
    }

    /** {@code active} counts those with a document in the period; {@code unassignedAmount} is walk-in bills (customers) or bills with no salesman. */
    @Schema(name = "SalesPerformanceSummary")
    public record Summary(long active, String amount, String previousAmount, String changePct, String unassignedAmount, String topShare, int topCount, Map<String, Long> byStatus) {
    }

    @Schema(name = "SalesPerformance")
    public record Report(String view, LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, Summary summary, List<Row> items, int page, int size, long totalItems, int totalPages, boolean cutShort,
            int growthPct, int declinePct) {
    }

    private static final List<String> STATUSES = List.of("NEW", "GROWING", "STEADY", "DECLINING", "DORMANT");
    private static final Set<String> FALLING = Set.of("DECLINING", "DORMANT");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final SalesRegister register;
    private final SalesHistory items;
    private final StaffPerformance staff;
    private final PurchaseHistory purchases;
    private final ReportExporter exporter;
    private final Properties properties;
    private final CustomerSalesService.Properties rules;
    private final PermissionChecker permissions;
    private final Clock clock;

    SalesPerformanceService(SalesRegister register, SalesHistory items, StaffPerformance staff, PurchaseHistory purchases, ReportExporter exporter, Properties properties, CustomerSalesService.Properties rules,
            PermissionChecker permissions, Clock clock) {
        this.register = register;
        this.items = items;
        this.staff = staff;
        this.purchases = purchases;
        this.exporter = exporter;
        this.properties = properties;
        this.rules = rules;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(String viewName, UUID branchId, LocalDate fromDate, LocalDate toDate, String q, String status, Integer page, Integer size) {
        View view = view(viewName);
        permissions.require(view.view);
        Built b = build(TenantContext.requireTenantId(), view, branchId, fromDate, toDate, q, status);
        List<Row> rows = b.rows();
        int sz = size == null || size < 1 ? rules.pageSize() : Math.min(size, rules.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int start = (int) Math.min((long) pg * sz, rows.size());
        return new Report(view.name(), b.from(), b.to(), b.previousFrom(), b.previousTo(), b.summary(), rows.subList(start, Math.min(start + sz, rows.size())), pg, sz, rows.size(), (rows.size() + sz - 1) / sz,
                b.cutShort(), rules.growthPct(), rules.declinePct());
    }

    public long export(String viewName, UUID branchId, LocalDate fromDate, LocalDate toDate, String q, String status, Sink sink) {
        View view = view(viewName);
        permissions.require(view.export);
        Built b = build(TenantContext.requireTenantId(), view, branchId, fromDate, toDate, q, status);
        List<Row> rows = b.rows();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("view", view.name());
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("branchId", branchId);
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        filters.put("status", status(status));
        return exporter.export(new Export(view.export, "sales-performance-" + view.name().toLowerCase(Locale.ROOT), "the sales performance report",
                List.of("Code", view.nameHeader, view.documentsHeader, view.amountHeader, "Previous period", "Change", "Change %", "Share %", "Average", "Status"), rows::size,
                (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())).stream()
                        .map(r -> List.of(text(r.code()), r.name(), String.valueOf(r.documents()), r.amount(), r.previousAmount(), r.changeAmount(), text(r.changePct()), r.sharePct(), r.averageDocument(), r.status())).toList(),
                filters), sink);
    }

    /** One customer, salesman, medicine or supplier in one period. An empty key is "none recorded" (walk-in, no salesman). */
    private record Figure(String key, String code, String name, long documents, BigDecimal amount) {
    }

    private record Period(Map<String, Figure> figures, boolean cut) {
    }

    private record Built(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, Summary summary, List<Row> rows, boolean cutShort) {
    }

    private Built build(UUID tenantId, View view, UUID branchId, LocalDate fromDate, LocalDate toDate, String q, String statusName) {
        String wanted = status(statusName);
        String search = SalesReportService.search(q);
        LocalDate to = toDate == null ? LocalDate.now(clock.withZone(INDIA)) : toDate;
        LocalDate from = fromDate == null ? to.minusDays(rules.defaultDays() - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw invalid("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.", "from");
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > rules.maxDays()) {
            throw invalid("REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + rules.maxDays() + " days.", "from");
        }
        LocalDate prevTo = from.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(days - 1);
        Period now = read(tenantId, view, branchId, from, to);
        Period before = read(tenantId, view, branchId, prevFrom, prevTo);

        BigDecimal total = sum(now);
        BigDecimal previousTotal = sum(before);
        Figure none = now.figures().get("");
        BigDecimal unassigned = none == null ? BigDecimal.ZERO : none.amount();
        BigDecimal named = total.subtract(unassigned);

        Set<String> keys = new LinkedHashSet<>(now.figures().keySet());
        keys.addAll(before.figures().keySet());
        keys.remove(""); // one figure in the summary, never a row
        List<Ranked> all = new ArrayList<>();
        for (String key : keys) {
            all.add(ranked(now.figures().get(key), before.figures().get(key), named));
        }
        all.sort(Comparator.comparing(Ranked::amount).reversed().thenComparing(Ranked::change).thenComparing(r -> r.row().name(), String.CASE_INSENSITIVE_ORDER).thenComparing(Ranked::key));
        BigDecimal top = all.stream().limit(rules.topCount()).map(Ranked::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        long active = all.stream().filter(r -> r.row().documents() > 0).count();

        // The summary is the whole business; the search narrows the list and the counts on the status buttons.
        String needle = search == null ? null : search.toLowerCase(Locale.ROOT);
        List<Ranked> found = needle == null ? all
                : all.stream().filter(r -> r.row().name().toLowerCase(Locale.ROOT).contains(needle) || text(r.row().code()).toLowerCase(Locale.ROOT).contains(needle)).toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        STATUSES.forEach(s -> counts.put(s, 0L));
        found.forEach(r -> counts.merge(r.row().status(), 1L, Long::sum));
        if (wanted != null) {
            found = found.stream().filter(r -> r.row().status().equals(wanted)).toList();
            if (FALLING.contains(wanted)) {
                // Those who fell the most first: they are the ones to call. The sort is stable, so ties keep the order above.
                found = found.stream().sorted(Comparator.comparing(Ranked::change)).toList();
            }
        }
        Summary summary = new Summary(active, two(total), two(previousTotal), plain(percent(total.subtract(previousTotal), previousTotal)), two(unassigned), two(orZero(percent(top, named))), rules.topCount(), counts);
        return new Built(from, to, prevFrom, prevTo, summary, found.stream().map(Ranked::row).toList(), now.cut() || before.cut());
    }

    private record Ranked(String key, Row row, BigDecimal amount, BigDecimal change) {
    }

    private Ranked ranked(Figure now, Figure before, BigDecimal named) {
        Figure any = now != null ? now : before;
        BigDecimal cur = now == null ? BigDecimal.ZERO : now.amount();
        BigDecimal prev = before == null ? BigDecimal.ZERO : before.amount();
        BigDecimal change = cur.subtract(prev);
        BigDecimal pct = percent(change, prev);
        long documents = now == null ? 0 : now.documents();
        BigDecimal average = documents == 0 ? BigDecimal.ZERO : cur.divide(BigDecimal.valueOf(documents), 2, RoundingMode.HALF_UP);
        Row row = new Row(recordId(any.key()), any.code(), any.name(), documents, two(cur), two(prev), two(change), plain(pct), two(orZero(percent(cur, named))), two(average), statusOf(now, before, change, pct));
        return new Ranked(any.key(), row, cur, change);
    }

    private String statusOf(Figure now, Figure before, BigDecimal change, BigDecimal pct) {
        if (now == null) {
            return "DORMANT";
        }
        if (before == null) {
            return "NEW";
        }
        if (pct == null) { // the period before was billed at nothing, so there is no percentage
            return change.signum() > 0 ? "GROWING" : "STEADY";
        }
        if (pct.compareTo(BigDecimal.valueOf(rules.growthPct())) >= 0) {
            return "GROWING";
        }
        return pct.compareTo(BigDecimal.valueOf(-rules.declinePct())) <= 0 ? "DECLINING" : "STEADY";
    }

    private Period read(UUID tenantId, View view, UUID branchId, LocalDate from, LocalDate to) {
        int limit = properties.scanLimit();
        List<Figure> rows = switch (view) {
            case CUSTOMER -> register.groups(tenantId, Grouping.CUSTOMER, new Filter(branchId, from, to, null), 0, limit + 1).stream()
                    .map(r -> new Figure(text(r.key()), null, text(r.label()), r.invoices(), r.total())).toList();
            case SALESMAN -> staff.rows(tenantId, StaffPerformance.By.SALESMAN, branchId, from, to).stream()
                    .filter(r -> r.bills() > 0) // a row can be there for a return or a cancelled bill only
                    .map(r -> new Figure(text(r.key()), null, text(r.name()), r.bills(), r.sales())).toList();
            case PRODUCT -> items.itemSales(tenantId, new ItemFilter(branchId, from, to, null), 0, limit + 1).stream()
                    .map(r -> new Figure(r.itemId().toString(), r.itemCode(), r.itemName(), r.invoiceCount(), r.total())).toList();
            case VENDOR -> purchases.supplierTotals(tenantId, new RegisterFilter(null, branchId, from, to, PurchaseHistory.POSTED, null), 0, limit + 1).stream()
                    .map(r -> new Figure(r.supplierId().toString(), null, r.supplierName(), r.invoiceCount(), r.grandTotal())).toList();
        };
        Map<String, Figure> figures = new LinkedHashMap<>();
        rows.stream().limit(limit).forEach(f -> figures.merge(f.key(), f, (a, b) -> new Figure(a.key(), a.code(), a.name(), a.documents() + b.documents(), a.amount().add(b.amount()))));
        return new Period(figures, rows.size() > limit);
    }

    /** The sales register keys a bill with a typed customer name by that name; only a master record has a UUID. */
    private static String recordId(String key) {
        try {
            return UUID.fromString(key).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static View view(String name) {
        try {
            return View.valueOf(name == null ? "" : name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw invalid("REPORTING_PERFORMANCE_VIEW_INVALID", "Choose customers, salesmen, medicines or suppliers.", "view");
        }
    }

    private static String status(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String s = name.trim().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(s)) {
            throw invalid("REPORTING_PERFORMANCE_STATUS_INVALID", "Choose a status from the list.", "status");
        }
        return s;
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static BigDecimal sum(Period p) {
        return p.figures().values().stream().map(Figure::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** {@code null} when there is nothing to compare with. */
    private static BigDecimal percent(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? null : part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal orZero(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static String plain(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    private static String text(String v) {
        return v == null ? "" : v;
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
