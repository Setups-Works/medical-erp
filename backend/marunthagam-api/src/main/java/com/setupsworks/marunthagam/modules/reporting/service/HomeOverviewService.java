package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptTotals;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.marunthagam.modules.reporting.repository.DashboardConfigStore;
import com.setupsworks.marunthagam.modules.reporting.repository.DashboardConfigStore.WidgetRow;
import com.setupsworks.marunthagam.modules.sales.api.BranchSales;
import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The period and branch view of the home dashboard. A figure is sent only with the permission of the widget that shows
 * the same thing ({@code dashboard_widget}), so no new rule lives in code. The comparison is the period of the same
 * length just before. Margin is the value before GST less the cost of the batches sold, as a percent of that value, over
 * bills whose cost is fully known.
 */
@Service
public class HomeOverviewService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int CHART_DAYS = 7;

    private final DashboardConfigStore config;
    private final PermissionChecker permissions;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final BranchSales sales;
    private final BranchStock stock;
    private final SalesFinanceTotals salesTotals;
    private final PurchaseFinanceTotals purchases;
    private final CustomerReceiptTotals receipts;
    private final FinanceDashboardService finance;
    private final FinancialYearLookup years;
    private final Clock clock;

    HomeOverviewService(DashboardConfigStore config, PermissionChecker permissions, BranchDirectory branches,
            BranchAccess access, BranchSales sales, BranchStock stock, SalesFinanceTotals salesTotals,
            PurchaseFinanceTotals purchases, CustomerReceiptTotals receipts, FinanceDashboardService finance,
            FinancialYearLookup years, Clock clock) {
        this.config = config;
        this.permissions = permissions;
        this.branches = branches;
        this.access = access;
        this.sales = sales;
        this.stock = stock;
        this.salesTotals = salesTotals;
        this.purchases = purchases;
        this.receipts = receipts;
        this.finance = finance;
        this.years = years;
        this.clock = clock;
    }

    /**
     * {@code value} is 2 dp money, or a 1 dp percent for MARGIN_PCT; null when it cannot be known. {@code change} is the
     * percent change against the earlier period (points for MARGIN_PCT); null when there is nothing to compare.
     */
    @Schema(name = "HomeKpi")
    public record Kpi(String key, String value, String change) {
    }

    @Schema(name = "HomeDay")
    public record Day(LocalDate date, String sales, String purchases) {
    }

    @Schema(name = "HomePaymentMode")
    public record PaymentMode(String paymentMode, String total, String sharePct) {
    }

    @Schema(name = "HomeOverview")
    public record HomeOverview(LocalDate from, LocalDate to, List<Kpi> kpis, List<Day> days,
            List<PaymentMode> paymentModes, String paymentTotal) {
    }

    @Transactional(readOnly = true)
    public HomeOverview get(UUID branchId, String period) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        List<BranchDirectory.BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = new LinkedHashSet<>(
                access.usable(tenantId, userId, all.stream().map(BranchDirectory.BranchSummary::id).toList()));
        if (branchId != null && !usable.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "REPORTING_BRANCH_NOT_FOUND", "Branch not found.");
        }
        Set<UUID> scope = branchId == null ? usable : Set.of(branchId);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate to = "YESTERDAY".equals(period) ? today.minusDays(1) : today;
        LocalDate from = switch (period) {
            case "TODAY", "YESTERDAY" -> to;
            case "DAYS_7" -> to.minusDays(6);
            case "DAYS_30" -> to.minusDays(29);
            case "FY" -> yearStart(branchId, all, today);
            default -> throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_PERIOD_INVALID", "Choose a period.");
        };
        LocalDate prevTo = from.minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(ChronoUnit.DAYS.between(from, to));

        List<WidgetRow> widgets = config.widgets();
        boolean seesSales = may(widgets, "TODAY_SALES");
        boolean seesPurchases = may(widgets, "TODAY_PURCHASES");
        boolean seesCollections = may(widgets, "CASH_COLLECTION");

        List<Kpi> kpis = new ArrayList<>();
        if (seesSales) {
            kpis.add(compared("SALES", billTotal(bills(tenantId, scope, from, to)),
                    billTotal(bills(tenantId, scope, prevFrom, prevTo))));
        }
        if (seesPurchases) {
            kpis.add(compared("PURCHASES", purchases.totals(tenantId, branchId, from, to).total(),
                    purchases.totals(tenantId, branchId, prevFrom, prevTo).total()));
        }
        if (may(widgets, "GROSS_MARGIN")) {
            BigDecimal now = marginPct(tenantId, bills(tenantId, scope, from, to));
            BigDecimal before = marginPct(tenantId, bills(tenantId, scope, prevFrom, prevTo));
            kpis.add(new Kpi("MARGIN_PCT", now == null ? null : now.toPlainString(),
                    now == null || before == null ? null : now.subtract(before).toPlainString()));
        }
        if (seesCollections) {
            kpis.add(compared("COLLECTED", collected(tenantId, branchId, from, to),
                    collected(tenantId, branchId, prevFrom, prevTo)));
        }
        if (may(widgets, "RECEIVABLES")) {
            kpis.add(new Kpi("RECEIVABLES", money(finance.receivables(tenantId)), null));
        }
        if (may(widgets, "PAYABLES")) {
            kpis.add(new Kpi("PAYABLES", money(finance.payables(tenantId)), null));
        }

        List<Day> days = new ArrayList<>();
        if (seesSales) {
            for (int back = CHART_DAYS - 1; back >= 0; back--) {
                LocalDate d = today.minusDays(back);
                days.add(new Day(d, money(billTotal(bills(tenantId, scope, d, d))),
                        seesPurchases ? money(purchases.totals(tenantId, branchId, d, d).total()) : null));
            }
        }

        List<PaymentMode> modes = new ArrayList<>();
        String modeTotal = null;
        if (seesCollections) {
            var rows = salesTotals.byPaymentMode(tenantId, branchId, from, to);
            BigDecimal sum = rows.stream().map(SalesFinanceTotals.ModeTotal::total).reduce(BigDecimal.ZERO, BigDecimal::add);
            modeTotal = money(sum);
            for (var m : rows) {
                modes.add(new PaymentMode(m.paymentMode(), money(m.total()),
                        sum.signum() == 0 ? "0" : m.total().multiply(HUNDRED).divide(sum, 0, RoundingMode.HALF_UP).toPlainString()));
            }
        }
        return new HomeOverview(from, to, kpis, days, modes, modeTotal);
    }

    private boolean may(List<WidgetRow> widgets, String code) {
        return widgets.stream().anyMatch(w -> w.code().equals(code) && permissions.has(w.permission()));
    }

    /** The start of the running financial year of the chosen (or head office) branch; the month's start without one. */
    private LocalDate yearStart(UUID branchId, List<BranchDirectory.BranchSummary> all, LocalDate today) {
        UUID id = branchId != null ? branchId
                : all.stream().filter(BranchDirectory.BranchSummary::headOffice).map(BranchDirectory.BranchSummary::id)
                        .findFirst().orElse(null);
        if (id == null) {
            return today.withDayOfMonth(1);
        }
        return years.forBranchOn(id, today).map(FinancialYearLookup.FinancialYearRef::startDate)
                .orElse(today.withDayOfMonth(1));
    }

    private List<BranchSales.Bill> bills(UUID tenantId, Set<UUID> scope, LocalDate from, LocalDate to) {
        return sales.posted(tenantId, from, to).stream().filter(b -> scope.contains(b.branchId())).toList();
    }

    private BigDecimal collected(UUID tenantId, UUID branchId, LocalDate from, LocalDate to) {
        return salesTotals.dayFigures(tenantId, branchId, from, to).paidAtBill()
                .add(receipts.received(tenantId, branchId, from, to));
    }

    private BigDecimal marginPct(UUID tenantId, List<BranchSales.Bill> bills) {
        if (bills.isEmpty()) {
            return null;
        }
        Map<UUID, BranchStock.SaleCost> costs = stock.saleCosts(tenantId, bills.stream().map(BranchSales.Bill::invoiceId).toList());
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        for (BranchSales.Bill b : bills) {
            BranchStock.SaleCost c = costs.get(b.invoiceId());
            if (c != null && b.lines() > 0 && c.costedLines() >= b.lines()) {
                taxable = taxable.add(b.taxable());
                cost = cost.add(c.cost());
            }
        }
        return taxable.signum() == 0 ? null : taxable.subtract(cost).multiply(HUNDRED).divide(taxable, 1, RoundingMode.HALF_UP);
    }

    private static BigDecimal billTotal(List<BranchSales.Bill> bills) {
        return bills.stream().map(BranchSales.Bill::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Kpi compared(String key, BigDecimal now, BigDecimal before) {
        String change = before.signum() <= 0 ? null
                : now.subtract(before).multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP).toPlainString();
        return new Kpi(key, money(now), change);
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
