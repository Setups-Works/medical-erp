package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The commission report of the Agents page (PTY-28): what each agent (or salesman) earns in a period, customer by
 * customer, from {@link CommissionFigures}. Needs reporting.commission.view, download .export (audited). It works out
 * commission; posting it to the books is the commission voucher (RPT-21).
 */
@Service
public class CommissionReportService {

    @ConfigurationProperties("meno.reporting.commission-report")
    public record Properties(@DefaultValue("30") int defaultDays, @DefaultValue("732") int maxDays,
            @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "AgentCommissionCustomer")
    public record Customer(UUID customerId, String name, long bills, String netSales, String percent,
            String commission) {
    }

    @Schema(name = "AgentCommissionRow")
    public record Row(UUID payeeId, String code, String name, boolean active, String percent, long bills, String sales,
            String returned, String netSales, String commission, List<Customer> customers) {
    }

    @Schema(name = "AgentCommissionTotals")
    public record Totals(long bills, String sales, String returned, String netSales, String commission) {
    }

    @Schema(name = "AgentCommissionReport")
    public record Report(LocalDate from, LocalDate to, String payeeType, String commissionOn, Totals totals,
            List<Row> items, int page, int size, long totalItems, int totalPages) {
    }

    private static final String VIEW = "reporting.commission.view";
    private static final String EXPORT = "reporting.commission.export";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final CommissionFigures figures;
    private final ReportExporter exporter;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    CommissionReportService(CommissionFigures figures, ReportExporter exporter, Properties properties,
            PermissionChecker permissions, Clock clock) {
        this.figures = figures;
        this.exporter = exporter;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(CommissionFigures.Payee type, LocalDate from, LocalDate to, String q, Integer page,
            Integer size) {
        permissions.require(VIEW);
        Built b = build(type, from, to, q);
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        int start = (int) Math.min((long) pg * sz, b.rows().size());
        return new Report(b.from(), b.to(), b.type().name(), figures.basis(), b.totals(),
                b.rows().subList(start, Math.min(start + sz, b.rows().size())), pg, sz, b.rows().size(),
                (b.rows().size() + sz - 1) / sz);
    }

    public long export(CommissionFigures.Payee type, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(EXPORT);
        Built b = build(type, from, to, q);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("type", b.type().name());
        filters.put("from", b.from().toString());
        filters.put("to", b.to().toString());
        filters.put("q", q == null || q.isBlank() ? null : q.trim());
        filters.put("commissionOn", figures.basis());
        return exporter.export(new Export(EXPORT, "agent-commission", "the commission report",
                List.of("Code", "Name", "Commission %", "Bills", "Sales", "Returned", "Net sales", "Commission"),
                () -> b.rows().size(),
                (offset, limit) -> b.rows()
                        .subList(Math.min(offset, b.rows().size()), Math.min(offset + limit, b.rows().size())).stream()
                        .map(r -> List.of(r.code(), r.name(), r.percent() == null ? "" : r.percent(),
                                String.valueOf(r.bills()), r.sales(), r.returned(), r.netSales(), r.commission()))
                        .toList(),
                filters), sink);
    }

    private record Built(CommissionFigures.Payee type, LocalDate from, LocalDate to, Totals totals, List<Row> rows) {
    }

    private Built build(CommissionFigures.Payee payee, LocalDate fromDate, LocalDate toDate, String q) {
        CommissionFigures.Payee type = payee == null ? CommissionFigures.Payee.AGENT : payee;
        LocalDate to = toDate == null ? LocalDate.now(clock.withZone(INDIA)) : toDate;
        LocalDate from = fromDate == null ? to.minusDays(properties.defaultDays() - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.").setProperty("field", "from");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE",
                    "Choose a period of at most " + properties.maxDays() + " days.").setProperty("field", "from");
        }
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase(Locale.ROOT);
        var lines = figures.lines(TenantContext.requireTenantId(), type, null, null, from, to).stream()
                .filter(l -> needle == null || l.name().toLowerCase(Locale.ROOT).contains(needle)
                        || l.code().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(CommissionFigures.Line::commission).reversed()
                        .thenComparing(CommissionFigures.Line::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        long bills = 0;
        BigDecimal sales = new BigDecimal("0.00");
        BigDecimal returned = new BigDecimal("0.00");
        BigDecimal net = new BigDecimal("0.00");
        BigDecimal commission = new BigDecimal("0.00");
        for (var l : lines) {
            bills += l.bills();
            sales = sales.add(l.sales());
            returned = returned.add(l.returned());
            net = net.add(l.netSales());
            commission = commission.add(l.commission());
        }
        List<Row> rows = lines.stream().map(l -> new Row(l.payeeId(), l.code(), l.name(), l.active(),
                text(l.masterPercent()), l.bills(), text(l.sales()), text(l.returned()), text(l.netSales()),
                text(l.commission()),
                l.customers().stream().map(c -> new Customer(c.partyId(), c.name(), c.bills(), text(c.netSales()),
                        text(c.percent()), text(c.commission()))).toList())).toList();
        return new Built(type, from, to,
                new Totals(bills, text(sales), text(returned), text(net), text(commission)), rows);
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }
}
