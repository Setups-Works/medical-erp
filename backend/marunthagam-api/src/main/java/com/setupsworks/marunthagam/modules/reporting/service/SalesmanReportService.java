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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanDirectory;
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
 * Salesman report (/reports/salesmen, WHS-09): for each salesman of the master (DOC-04), the customers assigned to them, the bills, sales, returns and net sales of a period by those customers, and the
 * commission: the salesman's commission percent on the net sales. The base is the value before GST by default ({@code meno.reporting.salesmen.commission-on} = TAXABLE or TOTAL); a salesman with no
 * percent set earns none and the row says so. Sales of customers with no salesman are one row, "No salesman". Salesmen with no sales are listed too. Builder's rule (confidence C): commission is worked out
 * on bills and returns of the period, not on money collected. Needs reporting.salesman.view, download .export (audited). Reuses the salesman master and {@link StaffPerformance}.
 */
@Service
public class SalesmanReportService {

    @ConfigurationProperties("meno.reporting.salesmen")
    public record Properties(@DefaultValue("30") int defaultDays, @DefaultValue("732") int maxDays, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "SalesmanReportRow")
    public record Row(String salesmanId, String code, String name, boolean active, String commissionPercent, long customers, long bills, String sales, String returned, String netSales, String commission) {
    }

    @Schema(name = "SalesmanReportTotals")
    public record Totals(long bills, String sales, String returned, String netSales, String commission) {
    }

    @Schema(name = "SalesmanReport")
    public record Report(LocalDate from, LocalDate to, String commissionOn, Totals totals, List<Row> items, int page, int size, long totalItems, int totalPages) {
    }

    private static final String VIEW = "reporting.salesman.view";
    private static final String EXPORT = "reporting.salesman.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final StaffPerformance staff;
    private final SalesmanDirectory directory;
    private final CommissionFigures figures;
    private final ReportExporter exporter;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    SalesmanReportService(StaffPerformance staff, SalesmanDirectory directory, CommissionFigures figures, ReportExporter exporter, Properties properties, PermissionChecker permissions, Clock clock) {
        this.staff = staff;
        this.directory = directory;
        this.figures = figures;
        this.exporter = exporter;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(UUID branchId, LocalDate from, LocalDate to, String q, Boolean activeOnly, Integer page, Integer size) {
        permissions.require(VIEW);
        Built b = build(TenantContext.requireTenantId(), branchId, from, to, q, activeOnly);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int offset = Math.min(pg * sz, b.rows().size());
        return new Report(b.from(), b.to(), b.basis(), b.totals(), b.rows().subList(offset, Math.min(offset + sz, b.rows().size())), pg, sz, b.rows().size(), (b.rows().size() + sz - 1) / sz);
    }

    public long export(UUID branchId, LocalDate from, LocalDate to, String q, Boolean activeOnly, Sink sink) {
        permissions.require(EXPORT);
        Built b = build(TenantContext.requireTenantId(), branchId, from, to, q, activeOnly);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("branchId", branchId);
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        filters.put("commissionOn", b.basis());
        return exporter.export(new Export(EXPORT, "salesman-commission", "the salesman report", List.of("Code", "Salesman", "Commission %", "Customers", "Bills", "Sales", "Returned", "Net sales", "Commission"),
                () -> b.rows().size(), (offset, limit) -> b.rows().subList(Math.min(offset, b.rows().size()), Math.min(offset + limit, b.rows().size())).stream()
                        .map(r -> List.of(r.code() == null ? "" : r.code(), r.name(), r.commissionPercent() == null ? "" : r.commissionPercent(), String.valueOf(r.customers()), String.valueOf(r.bills()), r.sales(), r.returned(), r.netSales(), r.commission())).toList(), filters), sink);
    }

    private record Built(LocalDate from, LocalDate to, String basis, Totals totals, List<Row> rows) {
    }

    private Built build(UUID tenantId, UUID branchId, LocalDate fromDate, LocalDate toDate, String q, Boolean activeOnly) {
        LocalDate to = toDate == null ? LocalDate.now(clock.withZone(INDIA)) : toDate;
        LocalDate from = fromDate == null ? to.minusDays(properties.defaultDays() - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        boolean taxable = !"TOTAL".equalsIgnoreCase(figures.basis());
        String needle = SalesReportService.search(q);
        Map<String, StaffPerformance.Row> sold = new LinkedHashMap<>();
        staff.rows(tenantId, StaffPerformance.By.SALESMAN, branchId, from, to).forEach(r -> sold.put(r.key(), r));
        List<Row> rows = new ArrayList<>();
        long bills = 0;
        BigDecimal tSales = BigDecimal.ZERO;
        BigDecimal tRet = BigDecimal.ZERO;
        BigDecimal tNet = BigDecimal.ZERO;
        BigDecimal tCom = BigDecimal.ZERO;
        List<SalesmanDirectory.Salesman> master = directory.all(tenantId);
        // Each customer's own commission % counts over the salesman's (PTY-28).
        Map<UUID, BigDecimal> earned = new LinkedHashMap<>();
        figures.lines(tenantId, CommissionFigures.Payee.SALESMAN, null, branchId, from, to)
                .forEach(l -> earned.put(l.payeeId(), l.commission()));
        for (var m : master) {
            if (Boolean.TRUE.equals(activeOnly) && !m.active()) {
                continue;
            }
            if (needle != null && !(m.name().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)) || m.code().toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT)))) {
                continue;
            }
            var r = sold.remove(m.id().toString());
            Row row = row(m.id().toString(), m.code(), m.name(), m.active(), m.commissionPercent(), m.customers(), r, taxable, earned.getOrDefault(m.id(), BigDecimal.ZERO));
            rows.add(row);
        }
        // Sales of customers with no salesman (or of one no longer in the master).
        var rest = sold.values().stream().filter(r -> needle == null || "no salesman".contains(needle.toLowerCase(Locale.ROOT))).toList();
        if (!rest.isEmpty() && !Boolean.TRUE.equals(activeOnly)) {
            long b0 = 0;
            BigDecimal s0 = BigDecimal.ZERO;
            BigDecimal r0 = BigDecimal.ZERO;
            BigDecimal n0 = BigDecimal.ZERO;
            for (var r : rest) {
                b0 += r.bills();
                s0 = s0.add(taxable ? r.taxable() : r.sales());
                r0 = r0.add(taxable ? r.returnedTaxable() : r.returned());
            }
            n0 = s0.subtract(r0);
            rows.add(new Row(null, null, "No salesman", true, null, 0, b0, two(s0), two(r0), two(n0), "0.00"));
        }
        for (Row r : rows) {
            bills += r.bills();
            tSales = tSales.add(new BigDecimal(r.sales()));
            tRet = tRet.add(new BigDecimal(r.returned()));
            tNet = tNet.add(new BigDecimal(r.netSales()));
            tCom = tCom.add(new BigDecimal(r.commission()));
        }
        rows.sort(Comparator.comparing((Row r) -> new BigDecimal(r.netSales())).reversed().thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        return new Built(from, to, taxable ? "TAXABLE" : "TOTAL", new Totals(bills, two(tSales), two(tRet), two(tNet), two(tCom)), rows);
    }

    private static Row row(String id, String code, String name, boolean active, BigDecimal percent, long customers, StaffPerformance.Row r, boolean taxable, BigDecimal commission) {
        BigDecimal sales = r == null ? BigDecimal.ZERO : taxable ? r.taxable() : r.sales();
        BigDecimal ret = r == null ? BigDecimal.ZERO : taxable ? r.returnedTaxable() : r.returned();
        BigDecimal net = sales.subtract(ret);
        return new Row(id, code, name, active, percent == null ? null : percent.setScale(2, RoundingMode.HALF_UP).toPlainString(), customers, r == null ? 0 : r.bills(), two(sales), two(ret), two(net), two(commission));
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
