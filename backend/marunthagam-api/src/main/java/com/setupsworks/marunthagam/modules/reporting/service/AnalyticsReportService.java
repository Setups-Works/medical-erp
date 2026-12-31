package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanDirectory;
import com.setupsworks.marunthagam.modules.sales.api.StaffPerformance;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** GST details (RPT-08), cash flow (ACX-12), commission and TDS (RPT-21) and customer retention (ANX-09). */
@Service
public class AnalyticsReportService {

    public enum Kind {
        GST("reporting.gst", "gst-tax-report", "the GST tax report"),
        CASH_FLOW("reporting.cashflow", "cash-flow", "the cash-flow report"),
        COMMISSIONS("reporting.commission", "commission-tds", "the commission and TDS register"),
        RETENTION("reporting.retention", "customer-retention", "customer retention");

        private final String permission;
        private final String file;
        private final String label;

        Kind(String permission, String file, String label) {
            this.permission = permission;
            this.file = file;
            this.label = label;
        }
    }

    @Schema(name = "ReportFigure")
    public record Figure(String label, String value) {
    }

    /** One table with its totals; every value is text so money stays exact. */
    @Schema(name = "AnalyticsReport")
    public record Report(LocalDate from, LocalDate to, String note, List<String> columns, List<List<String>> rows,
            List<Figure> totals) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int DEFAULT_DAYS = 183;
    private static final int MAX_DAYS = 732;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final NamedParameterJdbcTemplate jdbc;
    private final StaffPerformance staff;
    private final SalesmanDirectory salesmen;
    private final SettingsFacade settings;
    private final BranchAccess branchAccess;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;
    private final Clock clock;

    AnalyticsReportService(NamedParameterJdbcTemplate jdbc, StaffPerformance staff, SalesmanDirectory salesmen,
            SettingsFacade settings, BranchAccess branchAccess, ReportExporter exporter,
            PermissionChecker permissions, Clock clock) {
        this.jdbc = jdbc;
        this.staff = staff;
        this.salesmen = salesmen;
        this.settings = settings;
        this.branchAccess = branchAccess;
        this.exporter = exporter;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Report report(Kind kind, UUID branchId, LocalDate from, LocalDate to) {
        permissions.require(kind.permission + ".view");
        return build(kind, branchId, from, to);
    }

    public long export(Kind kind, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        permissions.require(kind.permission + ".export");
        Report r = report(kind, branchId, from, to);
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("from", r.from().toString());
        filters.put("to", r.to().toString());
        filters.put("branchId", branchId);
        return exporter.export(new Export(kind.permission + ".export", kind.file, kind.label, r.columns(),
                () -> r.rows().size(), (offset, limit) -> r.rows().subList(Math.min((int) offset, r.rows().size()),
                        (int) Math.min(offset + limit, r.rows().size())),
                filters), sink);
    }

    private Report build(Kind kind, UUID branchId, LocalDate fromDate, LocalDate toDate) {
        LocalDate to = toDate == null ? LocalDate.now(clock.withZone(INDIA)) : toDate;
        LocalDate from = fromDate == null ? to.minusDays(DEFAULT_DAYS - 1L) : fromDate;
        if (from.isAfter(to)) {
            throw bad("REPORTING_RANGE_INVALID", "The From date must be on or before the To date.");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
            throw bad("REPORTING_RANGE_TOO_LARGE", "Choose a period of at most " + MAX_DAYS + " days.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> branches = branches(tenantId, branchId);
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("from", from)
                .addValue("to", to).addValue("branches", branches);
        return switch (kind) {
            case GST -> gst(p, from, to);
            case CASH_FLOW -> cashFlow(p, from, to, branchId);
            case COMMISSIONS -> commissions(tenantId, branchId, from, to);
            case RETENTION -> retention(p, from, to);
        };
    }

    /** The branches the person may see, narrowed to the one asked for. */
    private Set<UUID> branches(UUID tenantId, UUID branchId) {
        List<UUID> all = jdbc.queryForList("select id from branch where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId), UUID.class);
        Set<UUID> mine = new LinkedHashSet<>(
                branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all));
        if (branchId != null) {
            if (!mine.contains(branchId)) {
                throw bad("REPORTING_BRANCH_UNKNOWN", "Choose one of your branches.");
            }
            return Set.of(branchId);
        }
        // A placeholder id that matches nothing keeps "in (...)" valid for a person with no branch.
        return mine.isEmpty() ? Set.of(new UUID(0, 0)) : mine;
    }

    // ---------------------------------------------------------------- GST details

    private Report gst(MapSqlParameterSource p, LocalDate from, LocalDate to) {
        String sql = """
                select %d as part, l.gst_rate as rate, sum(l.taxable) as taxable, sum(l.cgst) as cgst,
                       sum(l.sgst) as sgst, sum(l.igst) as igst
                  from %s l join %s d on d.id = l.%s and d.tenant_id = l.tenant_id
                 where d.tenant_id = :tenantId and d.status = 'POSTED' and d.%s between :from and :to
                   and d.branch_id in (:branches)
                 group by l.gst_rate
                """;
        String union = sql.formatted(1, "sales_line", "sales_invoice", "invoice_id", "doc_date")
                + " union all " + sql.formatted(2, "sales_return_line", "sales_return", "return_id", "return_date")
                + " union all " + sql.formatted(3, "purchase_line", "purchase_invoice", "invoice_id", "doc_date")
                + " union all " + sql.formatted(4, "purchase_return_line", "purchase_return", "return_id", "doc_date");
        String[] names = { "", "Sales", "Sales returns", "Purchases", "Purchase returns" };
        BigDecimal[] tax = { BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO };
        List<List<String>> rows = jdbc.query("select * from (" + union + ") x order by part, rate", p, (rs, i) -> {
            int part = rs.getInt("part");
            BigDecimal c = rs.getBigDecimal("cgst");
            BigDecimal s = rs.getBigDecimal("sgst");
            BigDecimal g = rs.getBigDecimal("igst");
            BigDecimal t = c.add(s).add(g);
            tax[part] = tax[part].add(t);
            return List.of(names[part], rs.getBigDecimal("rate").stripTrailingZeros().toPlainString() + "%",
                    money(rs.getBigDecimal("taxable")), money(c), money(s), money(g), money(t));
        });
        BigDecimal output = tax[1].subtract(tax[2]);
        BigDecimal input = tax[3].subtract(tax[4]);
        return new Report(from, to, "Prepared from posted bills. It is not a GST return and nothing is filed.",
                List.of("Type", "GST rate", "Taxable value", "CGST", "SGST", "IGST", "Total tax"), rows,
                List.of(new Figure("Output tax", money(output)), new Figure("Input tax", money(input)),
                        new Figure("Output less input", money(output.subtract(input)))));
    }

    // ---------------------------------------------------------------- cash flow

    private static final String CASH = """
            with recursive money as (
                select id from ledger_group where tenant_id = :tenantId
                   and system_code in ('CASH_IN_HAND', 'BANK_ACCOUNTS')
                union select g.id from ledger_group g join money m on g.parent_id = m.id where g.tenant_id = :tenantId),
            cash as (
                select a.id, a.opening_balance, a.opening_side from ledger_account a
                  left join system_ledger s on s.system_code = a.system_code
                 where a.tenant_id = :tenantId and (a.group_id in (select id from money)
                    or (a.group_id is null and s.group_code in ('CASH_IN_HAND', 'BANK_ACCOUNTS'))))
            """;

    private record Flow(String activity, String ledger, BigDecimal in, BigDecimal out) {
    }

    private Report cashFlow(MapSqlParameterSource p, LocalDate from, LocalDate to, UUID branchId) {
        // By double entry, the other side of every voucher that touches cash or bank adds up to the cash movement.
        List<Flow> flows = jdbc.query(CASH + """
                select coalesce(g.system_code, s.group_code, '') as grp, a.name,
                       sum(case when e.side = 'CR' then e.amount else 0 end) as inflow,
                       sum(case when e.side = 'DR' then e.amount else 0 end) as outflow
                  from voucher v
                  join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id
                  join ledger_account a on a.id = e.ledger_id and a.tenant_id = e.tenant_id
                  left join ledger_group g on g.id = a.group_id and g.tenant_id = a.tenant_id
                  left join system_ledger s on s.system_code = a.system_code
                 where v.tenant_id = :tenantId and v.voucher_date between :from and :to
                   and (v.branch_id is null or v.branch_id in (:branches))
                   and e.ledger_id not in (select id from cash)
                   and exists (select 1 from voucher_entry c where c.voucher_id = v.id and c.tenant_id = v.tenant_id
                                  and c.ledger_id in (select id from cash))
                 group by 1, 2""", p, (rs, i) -> new Flow(activity(rs.getString("grp")), rs.getString("name"),
                        rs.getBigDecimal("inflow"), rs.getBigDecimal("outflow")));
        List<List<String>> rows = flows.stream()
                .sorted(java.util.Comparator.comparing(Flow::activity).thenComparing(Flow::ledger))
                .map(f -> List.of(f.activity(), f.ledger(), money(f.in()), money(f.out()),
                        money(f.in().subtract(f.out()))))
                .toList();
        List<Figure> totals = new ArrayList<>();
        for (String activity : List.of("Operating", "Investing", "Financing")) {
            totals.add(new Figure(activity + " cash flow", money(flows.stream()
                    .filter(f -> f.activity().equals(activity)).map(f -> f.in().subtract(f.out()))
                    .reduce(BigDecimal.ZERO, BigDecimal::add))));
        }
        BigDecimal net = flows.stream().map(f -> f.in().subtract(f.out())).reduce(BigDecimal.ZERO, BigDecimal::add);
        totals.add(new Figure("Net change in cash and bank", money(net)));
        // Opening balances belong to the business, not to a branch.
        if (branchId == null) {
            BigDecimal opening = jdbc.queryForObject(CASH + """
                    select coalesce((select sum(case when opening_side = 'CR' then -opening_balance else opening_balance end) from cash), 0)
                         + coalesce((select sum(case when e.side = 'DR' then e.amount else -e.amount end)
                              from voucher v join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id
                             where v.tenant_id = :tenantId and v.voucher_date < :from
                               and e.ledger_id in (select id from cash)), 0)""", p, BigDecimal.class);
            totals.add(new Figure("Opening cash and bank", money(opening)));
            totals.add(new Figure("Closing cash and bank", money(opening.add(net))));
        }
        return new Report(from, to, "Direct method, from posted vouchers. Moves between cash and bank are left out.",
                List.of("Activity", "Ledger", "Money in", "Money out", "Net"), rows, totals);
    }

    private static String activity(String group) {
        return switch (group) {
            case "FIXED_ASSETS", "INVESTMENTS" -> "Investing";
            case "CAPITAL", "RESERVES", "LOANS", "SECURED_LOANS", "UNSECURED_LOANS" -> "Financing";
            default -> "Operating";
        };
    }

    // ---------------------------------------------------------------- commission and TDS

    private Report commissions(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        BigDecimal tdsPercent = BigDecimal.valueOf(settings.number("reporting.commission_tds_basis_points"))
                .movePointLeft(2);
        BigDecimal threshold = BigDecimal.valueOf(settings.number("reporting.commission_tds_threshold"));
        Map<String, StaffPerformance.Row> sold = new LinkedHashMap<>();
        staff.rows(tenantId, StaffPerformance.By.SALESMAN, branchId, from, to).forEach(r -> sold.put(r.key(), r));
        List<List<String>> rows = new ArrayList<>();
        BigDecimal totalCommission = BigDecimal.ZERO;
        BigDecimal totalTds = BigDecimal.ZERO;
        for (var m : salesmen.all(tenantId)) {
            var r = sold.get(m.id().toString());
            if (r == null || m.commissionPercent() == null) {
                continue;
            }
            BigDecimal base = r.taxable().subtract(r.returnedTaxable());
            BigDecimal commission = base.multiply(m.commissionPercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
            boolean applies = tdsPercent.signum() > 0 && commission.compareTo(threshold) > 0;
            BigDecimal tds = applies ? commission.multiply(tdsPercent).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            totalCommission = totalCommission.add(commission);
            totalTds = totalTds.add(tds);
            rows.add(List.of(m.code(), m.name(), money(base), m.commissionPercent().stripTrailingZeros().toPlainString(),
                    money(commission), applies ? "Commission (194H / 393)" : "",
                    applies ? tdsPercent.stripTrailingZeros().toPlainString() : "0", money(tds),
                    money(commission.subtract(tds))));
        }
        return new Report(from, to,
                "Worked out on sales before GST. Set the TDS rate in Settings after your accountant confirms it.",
                List.of("Code", "Salesman", "Sales", "Commission %", "Commission", "TDS section", "TDS %", "TDS",
                        "Payable"),
                rows, List.of(new Figure("Commission", money(totalCommission)), new Figure("TDS", money(totalTds)),
                        new Figure("Payable", money(totalCommission.subtract(totalTds)))));
    }

    // ---------------------------------------------------------------- customer retention

    private Report retention(MapSqlParameterSource p, LocalDate from, LocalDate to) {
        int lapsedDays = settings.number("reporting.lapsed_customer_days");
        BigDecimal grace = BigDecimal.ONE.add(
                BigDecimal.valueOf(settings.number("reporting.refill_grace_percent")).movePointLeft(2));
        Map<UUID, List<LocalDate>> visits = new LinkedHashMap<>();
        jdbc.query("""
                select distinct party_id, doc_date from sales_invoice
                 where tenant_id = :tenantId and status = 'POSTED' and party_id is not null and doc_date <= :to
                   and branch_id in (:branches)
                 order by party_id, doc_date""", p, rs -> {
            visits.computeIfAbsent(rs.getObject("party_id", UUID.class), k -> new ArrayList<>())
                    .add(rs.getObject("doc_date", LocalDate.class));
        });
        Map<String, List<LocalDate>> medicines = new LinkedHashMap<>();
        jdbc.query("""
                select distinct d.party_id, l.item_id, d.doc_date
                  from sales_line l join sales_invoice d on d.id = l.invoice_id and d.tenant_id = l.tenant_id
                 where d.tenant_id = :tenantId and d.status = 'POSTED' and d.party_id is not null
                   and d.doc_date <= :to and d.branch_id in (:branches)
                 order by d.party_id, l.item_id, d.doc_date""", p, rs -> {
            medicines.computeIfAbsent(rs.getString("party_id") + rs.getString("item_id"), k -> new ArrayList<>())
                    .add(rs.getObject("doc_date", LocalDate.class));
        });
        Map<YearMonth, int[]> refills = refills(medicines.values(), grace, to);
        List<List<String>> rows = new ArrayList<>();
        for (YearMonth month = YearMonth.from(from); !month.isAfter(YearMonth.from(to)); month = month.plusMonths(1)) {
            LocalDate start = month.atDay(1).isBefore(from) ? from : month.atDay(1);
            LocalDate end = month.atEndOfMonth().isAfter(to) ? to : month.atEndOfMonth();
            int fresh = 0;
            int repeat = 0;
            int lapsed = 0;
            for (List<LocalDate> dates : visits.values()) {
                LocalDate last = null;
                boolean bought = false;
                for (LocalDate d : dates) {
                    if (d.isAfter(end)) {
                        break;
                    }
                    last = d;
                    bought |= !d.isBefore(start);
                }
                if (bought) {
                    if (dates.get(0).isBefore(start)) {
                        repeat++;
                    } else {
                        fresh++;
                    }
                } else if (last != null && ChronoUnit.DAYS.between(last, end) > lapsedDays) {
                    lapsed++;
                }
            }
            int[] r = refills.getOrDefault(month, new int[2]);
            rows.add(List.of(month.toString(), String.valueOf(fresh), String.valueOf(repeat), String.valueOf(lapsed),
                    String.valueOf(r[1]), String.valueOf(r[0]), r[1] == 0 ? "" : percent(r[0], r[1])));
        }
        return new Report(from, to,
                "Billed customers only, not walk-ins. A refill is due once a medicine has been bought twice.",
                List.of("Month", "New", "Repeat", "Lapsed", "Refills due", "Refilled on time", "On time %"), rows,
                List.of(new Figure("Lapsed after (days)", String.valueOf(lapsedDays))));
    }

    /**
     * Per month the refill fell due: [on time, due]. The usual gap is the average of the earlier gaps; the refill is
     * due that long (plus the grace) after the last purchase.
     */
    static Map<YearMonth, int[]> refills(Collection<List<LocalDate>> purchases, BigDecimal grace, LocalDate to) {
        Map<YearMonth, int[]> months = new LinkedHashMap<>();
        for (List<LocalDate> dates : purchases) {
            for (int i = 1; i < dates.size(); i++) {
                long usual = Math.max(1, ChronoUnit.DAYS.between(dates.get(0), dates.get(i)) / i);
                LocalDate due = dates.get(i).plusDays(
                        BigDecimal.valueOf(usual).multiply(grace).setScale(0, RoundingMode.CEILING).longValue());
                LocalDate next = i + 1 < dates.size() ? dates.get(i + 1) : null;
                boolean onTime = next != null && !next.isAfter(due);
                if (!onTime && due.isAfter(to)) {
                    continue; // still open
                }
                int[] count = months.computeIfAbsent(YearMonth.from(due), k -> new int[2]);
                count[0] += onTime ? 1 : 0;
                count[1]++;
            }
        }
        return months;
    }

    private static String percent(int part, int whole) {
        return BigDecimal.valueOf(part).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(whole), 0, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
