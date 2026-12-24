package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Filter;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Grouping;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer-wise sales (/reports/sales/customers, RPT-02, ANX-03): every customer's sales in a period against the period of the same length just before it, with the change, the share of sales and a
 * status: NEW (bought now, not before), GROWING or DECLINING (the change is at least {@code growth-pct} / {@code decline-pct}), STEADY, or DORMANT (bought before, nothing now). Built from the posted-bill
 * register by customer through {@link SalesRegister}; walk-in bills (no customer) are one figure in the summary, never a row. Builder's thresholds, configuration (confidence C, RESEARCHED_ANSWERS.md).
 * View needs reporting.salesregister.view, download reporting.salesregister.export.
 */
@Service
public class CustomerSalesService {

    @ConfigurationProperties("meno.reporting.customer-sales")
    public record Properties(@DefaultValue("90") int defaultDays, @DefaultValue("20") int growthPct, @DefaultValue("20") int declinePct, @DefaultValue("2000") int scanLimit, @DefaultValue("732") int maxDays,
            @DefaultValue("10") int topCount, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "CustomerSalesRow")
    public record Row(String customerId, String name, long bills, String sales, String previousSales, String changePct, String sharePct, String averageBill, String status) {
    }

    @Schema(name = "CustomerSalesSummary")
    public record Summary(long customers, String sales, String walkInSales, String topShare, Map<String, Long> byStatus) {
    }

    @Schema(name = "CustomerSales")
    public record CustomerSales(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, Summary summary, List<Row> items, int page, int size, long totalItems, int totalPages, boolean cutShort,
            int growthPct, int declinePct) {
    }

    private static final String VIEW = SalesRegisterReportService.VIEW;
    private static final String EXPORT = SalesRegisterReportService.EXPORT;
    private static final List<String> STATUSES = List.of("NEW", "GROWING", "STEADY", "DECLINING", "DORMANT");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final SalesRegister sales;
    private final ReportExporter exporter;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    CustomerSalesService(SalesRegister sales, ReportExporter exporter, Properties properties, PermissionChecker permissions, Clock clock) {
        this.sales = sales;
        this.exporter = exporter;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CustomerSales report(UUID branchId, LocalDate fromDate, LocalDate toDate, String q, String status, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Built b = build(tenantId, branchId, fromDate, toDate, q);
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (wanted != null && !STATUSES.contains(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_CUSTOMER_STATUS_INVALID", "Choose a status from the list.").setProperty("field", "status");
        }
        List<Row> rows = wanted == null ? b.rows() : b.rows().stream().filter(r -> r.status().equals(wanted)).toList();
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int offset = Math.min(pg * sz, rows.size());
        List<Row> items = rows.subList(offset, Math.min(offset + sz, rows.size()));
        return new CustomerSales(b.from(), b.to(), b.previousFrom(), b.previousTo(), b.summary(), items, pg, sz, rows.size(), (rows.size() + sz - 1) / sz, b.cutShort(), properties.growthPct(), properties.declinePct());
    }

    public long export(UUID branchId, LocalDate fromDate, LocalDate toDate, String q, String status, Sink sink) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        Built b = build(tenantId, branchId, fromDate, toDate, q);
        String wanted = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        List<Row> rows = wanted == null ? b.rows() : b.rows().stream().filter(r -> r.status().equals(wanted)).toList();
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("branchId", branchId);
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        filters.put("status", wanted);
        return exporter.export(new Export(EXPORT, "sales-by-customer-performance", "the customer-wise sales", List.of("Customer", "Bills", "Sales", "Previous period", "Change %", "Share %", "Average bill", "Status"), () -> rows.size(),
                (offset, limit) -> rows.subList(Math.min(offset, rows.size()), Math.min(offset + limit, rows.size())).stream()
                        .map(r -> List.of(r.name(), String.valueOf(r.bills()), r.sales(), r.previousSales(), r.changePct() == null ? "" : r.changePct(), r.sharePct(), r.averageBill(), r.status())).toList(), filters), sink);
    }

    private record Built(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo, Summary summary, List<Row> rows, boolean cutShort) {
    }

    private Built build(UUID tenantId, UUID branchId, LocalDate fromDate, LocalDate toDate, String q) {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        LocalDate to = toDate == null ? today : toDate;
        LocalDate from = fromDate == null ? to.minusDays(properties.defaultDays() - 1L) : fromDate;
        Filter probe = new Filter(branchId, from, to, SalesReportService.search(q));
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        if (days > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        LocalDate prevTo = from.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(days - 1);
        Filter now = probe;
        Filter before = new Filter(branchId, prevFrom, prevTo, probe.q());
        long count = sales.groupCount(tenantId, Grouping.CUSTOMER, now);
        long countBefore = sales.groupCount(tenantId, Grouping.CUSTOMER, before);
        boolean cut = count > properties.scanLimit() || countBefore > properties.scanLimit();
        Map<String, SalesRegister.GroupRow> current = new LinkedHashMap<>();
        sales.groups(tenantId, Grouping.CUSTOMER, now, 0, properties.scanLimit()).forEach(r -> current.put(r.key(), r));
        Map<String, SalesRegister.GroupRow> previous = new HashMap<>();
        sales.groups(tenantId, Grouping.CUSTOMER, before, 0, properties.scanLimit()).forEach(r -> previous.put(r.key(), r));

        BigDecimal total = BigDecimal.ZERO;
        BigDecimal walkIn = BigDecimal.ZERO;
        for (var e : current.entrySet()) {
            total = total.add(e.getValue().total());
            if (e.getKey() == null || e.getKey().isEmpty()) {
                walkIn = walkIn.add(e.getValue().total());
            }
        }
        BigDecimal named = total.subtract(walkIn);
        List<Row> rows = new ArrayList<>();
        Map<String, Long> counts = new LinkedHashMap<>();
        STATUSES.forEach(s -> counts.put(s, 0L));
        java.util.Set<String> keys = new java.util.LinkedHashSet<>(current.keySet());
        previous.keySet().stream().filter(k -> !current.containsKey(k)).forEach(keys::add);
        for (String key : keys) {
            if (key == null || key.isEmpty()) {
                continue; // walk-in bills are one figure in the summary
            }
            var c = current.get(key);
            var p = previous.get(key);
            BigDecimal cur = c == null ? BigDecimal.ZERO : c.total();
            BigDecimal prev = p == null ? BigDecimal.ZERO : p.total();
            String label = c != null ? c.label() : p.label();
            String st = status(cur, prev);
            counts.merge(st, 1L, Long::sum);
            BigDecimal change = prev.signum() == 0 ? null : cur.subtract(prev).multiply(BigDecimal.valueOf(100)).divide(prev, 2, RoundingMode.HALF_UP);
            BigDecimal share = named.signum() == 0 ? BigDecimal.ZERO : cur.multiply(BigDecimal.valueOf(100)).divide(named, 2, RoundingMode.HALF_UP);
            long bills = c == null ? 0 : c.invoices();
            BigDecimal avg = bills == 0 ? BigDecimal.ZERO : cur.divide(BigDecimal.valueOf(bills), 2, RoundingMode.HALF_UP);
            rows.add(new Row(key, label, bills, two(cur), two(prev), change == null ? null : change.toPlainString(), share.toPlainString(), two(avg), st));
        }
        // Biggest sales first; the dormant (no sales now) by what they bought before.
        rows.sort(Comparator.comparing((Row r) -> new BigDecimal(r.sales())).reversed().thenComparing(r -> new BigDecimal(r.previousSales()), Comparator.reverseOrder()).thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        BigDecimal top = rows.stream().limit(properties.topCount()).map(r -> new BigDecimal(r.sales())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal topShare = named.signum() == 0 ? BigDecimal.ZERO : top.multiply(BigDecimal.valueOf(100)).divide(named, 2, RoundingMode.HALF_UP);
        long customers = rows.stream().filter(r -> new BigDecimal(r.sales()).signum() > 0).count();
        return new Built(from, to, prevFrom, prevTo, new Summary(customers, two(total), two(walkIn), topShare.toPlainString(), counts), rows, cut);
    }

    private String status(BigDecimal cur, BigDecimal prev) {
        if (cur.signum() <= 0) {
            return "DORMANT";
        }
        if (prev.signum() <= 0) {
            return "NEW";
        }
        BigDecimal change = cur.subtract(prev).multiply(BigDecimal.valueOf(100)).divide(prev, 2, RoundingMode.HALF_UP);
        if (change.compareTo(BigDecimal.valueOf(properties.growthPct())) >= 0) {
            return "GROWING";
        }
        return change.compareTo(BigDecimal.valueOf(-properties.declinePct())) <= 0 ? "DECLINING" : "STEADY";
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
