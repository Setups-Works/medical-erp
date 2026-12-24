package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
import com.setupsworks.marunthagam.modules.sales.api.StaffPerformance;
import com.setupsworks.marunthagam.modules.sales.api.StaffPerformance.By;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Staff performance (/reports/staff-performance, ANX-08): per person (who made the bill), salesman (the one on the customer's sales setup) or outlet, the bills, sales, average bill, discounts given and their
 * share of the value before discounts, sales returns and bills cancelled; and the counter shifts of the POS register. Built from {@link StaffPerformance} and {@link SalesRegister}. Needs
 * reporting.staff.view, download reporting.staff.export (audited). Rates are informational, nothing is ranked or judged by the server.
 */
@Service
public class StaffPerformanceReportService {

    @ConfigurationProperties("meno.reporting.staff-performance")
    public record Properties(@DefaultValue("30") int defaultDays, @DefaultValue("732") int maxDays, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize, @DefaultValue("1000") int scanLimit) {
    }

    @Schema(name = "StaffPerformanceRow")
    public record Row(String key, String name, long bills, String sales, String averageBill, String discount, String discountPct, long returns, String returned, long cancelled, String cancelledValue) {
    }

    @Schema(name = "StaffPerformanceTotals")
    public record Totals(long bills, String sales, String averageBill, String discount, String returned, String cancelledValue) {
    }

    @Schema(name = "StaffPerformance")
    public record Report(String by, LocalDate from, LocalDate to, Totals totals, List<Row> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CounterShiftRow")
    public record CounterRow(UUID shiftId, String branchName, String cashierName, Instant openedAt, Instant closedAt, long bills, String sales, String averageBill) {
    }

    @Schema(name = "CounterShiftPage")
    public record CounterPage(LocalDate from, LocalDate to, List<CounterRow> items, int page, int size, long totalItems, int totalPages) {
    }

    private static final String VIEW = "reporting.staff.view";
    private static final String EXPORT = "reporting.staff.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final StaffPerformance staff;
    private final SalesRegister register;
    private final ReportExporter exporter;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    StaffPerformanceReportService(StaffPerformance staff, SalesRegister register, ReportExporter exporter, Properties properties, PermissionChecker permissions, Clock clock) {
        this.staff = staff;
        this.register = register;
        this.exporter = exporter;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(String by, UUID branchId, LocalDate from, LocalDate to, String q, Integer page, Integer size) {
        permissions.require(VIEW);
        Built b = build(TenantContext.requireTenantId(), by, branchId, from, to, q);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int offset = Math.min(pg * sz, b.rows().size());
        return new Report(b.by().name(), b.from(), b.to(), b.totals(), b.rows().subList(offset, Math.min(offset + sz, b.rows().size())), pg, sz, b.rows().size(), (b.rows().size() + sz - 1) / sz);
    }

    public long export(String by, UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(EXPORT);
        Built b = build(TenantContext.requireTenantId(), by, branchId, from, to, q);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("by", b.by().name());
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("branchId", branchId);
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        String label = b.by() == By.USER ? "Person" : b.by() == By.SALESMAN ? "Salesman" : "Outlet";
        return exporter.export(new Export(EXPORT, "staff-performance-" + b.by().name().toLowerCase(Locale.ROOT), "the staff performance by " + label.toLowerCase(Locale.ROOT), List.of(label, "Bills", "Sales", "Average bill", "Discount", "Discount %", "Returns", "Returned", "Cancelled bills", "Cancelled value"),
                () -> b.rows().size(), (offset, limit) -> b.rows().subList(Math.min(offset, b.rows().size()), Math.min(offset + limit, b.rows().size())).stream()
                        .map(r -> List.of(r.name(), String.valueOf(r.bills()), r.sales(), r.averageBill(), r.discount(), r.discountPct() == null ? "" : r.discountPct(), String.valueOf(r.returns()), r.returned(), String.valueOf(r.cancelled()), r.cancelledValue())).toList(), filters), sink);
    }

    /** The counter shifts of the POS register in the period, newest first. */
    @Transactional(readOnly = true)
    public CounterPage counters(UUID branchId, LocalDate fromDate, LocalDate toDate, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate[] range = range(fromDate, toDate);
        var filter = new SalesRegister.Filter(branchId, range[0], range[1], null);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        long total = register.shiftCount(tenantId, filter);
        List<CounterRow> rows = (long) pg * sz >= total ? List.of() : register.shifts(tenantId, filter, pg * sz, sz).stream()
                .map(s -> new CounterRow(s.shiftId(), s.branchName(), s.cashierName(), s.openedAt(), s.closedAt(), s.bills(), two(s.total()), two(s.bills() == 0 ? BigDecimal.ZERO : s.total().divide(BigDecimal.valueOf(s.bills()), 2, RoundingMode.HALF_UP)))).toList();
        return new CounterPage(range[0], range[1], rows, pg, sz, total, (int) ((total + sz - 1) / sz));
    }

    private record Built(By by, LocalDate from, LocalDate to, Totals totals, List<Row> rows) {
    }

    private LocalDate[] range(LocalDate fromDate, LocalDate toDate) {
        LocalDate to = toDate == null ? LocalDate.now(clock.withZone(INDIA)) : toDate;
        LocalDate from = fromDate == null ? to.minusDays(properties.defaultDays() - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID", "The From date must be on or before the To date.").setProperty("field", "from");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        return new LocalDate[] { from, to };
    }

    private Built build(UUID tenantId, String byText, UUID branchId, LocalDate fromDate, LocalDate toDate, String q) {
        By by;
        try {
            by = By.valueOf(byText == null ? "" : byText.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_STAFF_BY_INVALID", "Choose person, salesman or outlet.").setProperty("field", "by");
        }
        LocalDate[] range = range(fromDate, toDate);
        String needle = SalesReportService.search(q);
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal discount = BigDecimal.ZERO;
        BigDecimal returned = BigDecimal.ZERO;
        BigDecimal cancelledValue = BigDecimal.ZERO;
        long bills = 0;
        List<Row> rows = new java.util.ArrayList<>();
        for (var r : staff.rows(tenantId, by, branchId, range[0], range[1])) {
            String name = r.name() == null || r.name().isBlank() ? (r.key().isEmpty() ? "None recorded" : r.key()) : r.name();
            if (needle != null && !name.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT))) {
                continue;
            }
            BigDecimal avg = r.bills() == 0 ? BigDecimal.ZERO : r.sales().divide(BigDecimal.valueOf(r.bills()), 2, RoundingMode.HALF_UP);
            BigDecimal pct = r.gross().signum() == 0 ? null : r.discount().multiply(BigDecimal.valueOf(100)).divide(r.gross(), 2, RoundingMode.HALF_UP);
            rows.add(new Row(r.key().isEmpty() ? null : r.key(), name, r.bills(), two(r.sales()), two(avg), two(r.discount()), pct == null ? null : pct.toPlainString(), r.returns(), two(r.returned()), r.cancelled(), two(r.cancelledValue())));
            bills += r.bills();
            sales = sales.add(r.sales());
            gross = gross.add(r.gross());
            discount = discount.add(r.discount());
            returned = returned.add(r.returned());
            cancelledValue = cancelledValue.add(r.cancelledValue());
        }
        BigDecimal avg = bills == 0 ? BigDecimal.ZERO : sales.divide(BigDecimal.valueOf(bills), 2, RoundingMode.HALF_UP);
        return new Built(by, range[0], range[1], new Totals(bills, two(sales), two(avg), two(discount), two(returned), two(cancelledValue)), rows);
    }

    private static String two(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
