package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptTotals;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.marunthagam.modules.reporting.repository.DashboardConfigStore;
import com.setupsworks.marunthagam.modules.reporting.repository.DashboardConfigStore.WidgetRow;
import com.setupsworks.marunthagam.modules.returns.api.CreditNoteTotals;
import com.setupsworks.marunthagam.modules.sales.api.BranchSales;
import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantEdition;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The home dashboard (/dashboard): RPT-01 (the owner's day), DSH-08 (the widget library), DSH-01 (where each person
 * lands) and ANX-05 (plain-language highlights).
 *
 * <p>Dashboards are configuration, not code: the widgets and their permissions come from {@code dashboard_widget}, the
 * landing rules from {@code dashboard_landing}. A widget the person may not see is left out of the answer (never sent and
 * hidden in the screen), and a widget the person may see but whose data does not exist says why instead of showing 0.
 * Branch scope: figures built from bills and stock cover only the branches the person may use; the money-book figures
 * (net sales, collections, credit sales, receivables, payables, purchases) are business-wide and sit behind the
 * permissions that only all-branch roles hold.
 *
 * <p>Rules this task set itself (builder's, confidence C, RESEARCHED_ANSWERS.md): "today" is the India date; margin =
 * value before GST less the cost of the batches sold, over today's bills whose cost is fully known; collected = what was
 * handed over at the bill (tendered less change) plus customer receipts today; credit sales = today's bills less what was
 * handed over; net sales = today's sales less today's posted credit notes; low stock = medicines at or below their
 * reorder level; slow-moving = medicines in stock with no sale in the last {@code slowDays} days; fast-moving = most units
 * in the last {@code fastDays} days; an insight appears when month to date moved by at least the configured percent
 * against the same days of last month.
 */
@Service
@EnableConfigurationProperties(HomeDashboardProperties.class)
public class HomeDashboardService {

    public static final String READY = "READY";
    public static final String NOT_AVAILABLE = "NOT_AVAILABLE";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final DashboardConfigStore config;
    private final PermissionChecker permissions;
    private final BranchSales sales;
    private final BranchStock stock;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final SalesFinanceTotals salesTotals;
    private final PurchaseFinanceTotals purchases;
    private final CustomerReceiptTotals receipts;
    private final CreditNoteTotals creditNotes;
    private final ReorderFacts reorder;
    private final SalesHistory history;
    private final FinanceDashboardService finance;
    private final HomeDashboardProperties props;
    private final TenantEdition edition;
    private final Clock clock;

    HomeDashboardService(DashboardConfigStore config, PermissionChecker permissions, BranchSales sales,
            BranchStock stock, BranchDirectory branches, BranchAccess access, SalesFinanceTotals salesTotals,
            PurchaseFinanceTotals purchases, CustomerReceiptTotals receipts, CreditNoteTotals creditNotes,
            ReorderFacts reorder, SalesHistory history, FinanceDashboardService finance, HomeDashboardProperties props,
            TenantEdition edition, Clock clock) {
        this.config = config;
        this.permissions = permissions;
        this.sales = sales;
        this.stock = stock;
        this.branches = branches;
        this.access = access;
        this.salesTotals = salesTotals;
        this.purchases = purchases;
        this.receipts = receipts;
        this.creditNotes = creditNotes;
        this.reorder = reorder;
        this.history = history;
        this.finance = finance;
        this.props = props;
        this.edition = edition;
        this.clock = clock;
    }

    /** One row of a list widget; {@code value} is decimal text. */
    @Schema(name = "HomeWidgetRow")
    public record Row(String label, String value) {
    }

    /**
     * One widget. {@code status} READY has {@code value} (MONEY: 2 dp text, COUNT: whole-number text) or {@code rows}
     * (LIST); NOT_AVAILABLE has a {@code reason}. {@code route} is where the figure is explained.
     */
    @Schema(name = "HomeWidget")
    public record Widget(String code, String group, String label, String kind, String status, String value,
            List<Row> rows, String reason, String route) {
    }

    /** A plain-language highlight; the screen writes the sentence for {@code code} from {@code params}. */
    @Schema(name = "HomeInsight")
    public record Insight(String code, String tone, String route, Map<String, String> params) {
    }

    @Schema(name = "HomeDashboard")
    public record HomeDashboard(LocalDate date, String landing, List<Widget> widgets, List<Insight> insights) {
    }

    @Transactional(readOnly = true)
    public HomeDashboard get() {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Scope scope = new Scope(tenantId, today, usable(tenantId, userId));
        List<Widget> widgets = new ArrayList<>();
        for (WidgetRow w : config.widgets()) {
            if (permissions.has(w.permission())) {
                widgets.add(widget(w, scope));
            }
        }
        return new HomeDashboard(today, landing(), widgets, insights(scope));
    }

    /** The first landing rule of the business's edition whose permission the person holds; the fallback has none. */
    public String landing() {
        for (var row : config.landing()) {
            if ((row.permission() == null || permissions.has(row.permission())) && edition.includes(row.edition())) {
                return row.route();
            }
        }
        return "/dashboard";
    }

    // ------------------------------------------------------------------ widgets

    private Widget widget(WidgetRow w, Scope s) {
        UUID t = s.tenantId();
        LocalDate d = s.today();
        return switch (w.code()) {
            case "TODAY_SALES" -> money(w, s.bills(d, d).stream().map(BranchSales.Bill::total).reduce(BigDecimal.ZERO, BigDecimal::add));
            case "NET_SALES" -> money(w, salesTotals.totals(t, d, d).total().subtract(creditNotes.salesReturns(t, d, d)));
            case "INVOICES" -> count(w, s.bills(d, d).size());
            case "GROSS_MARGIN" -> margin(w, s);
            case "CASH_COLLECTION" -> money(w, salesTotals.dayFigures(t, d, d).paidAtBill().add(receipts.received(t, d, d)));
            case "CREDIT_SALES" -> money(w, salesTotals.dayFigures(t, d, d).onCredit());
            case "RECEIVABLES" -> money(w, finance.receivables(t));
            case "PAYABLES" -> money(w, finance.payables(t));
            case "TODAY_PURCHASES" -> money(w, purchases.totals(t, d, d).total());
            case "LOW_STOCK" -> count(w, lowStock(s));
            case "NEAR_EXPIRY" -> count(w, s.onHand().values().stream().mapToLong(BranchStock.Figures::nearExpiryBatches).sum());
            case "EXPIRED" -> count(w, s.onHand().values().stream().mapToLong(BranchStock.Figures::expiredBatches).sum());
            case "FAST_MOVING" -> fastMoving(w, s);
            case "SLOW_MOVING" -> count(w, slowMoving(s));
            case "BRANCH_PERFORMANCE" -> branchPerformance(w, s);
            default -> new Widget(w.code(), w.group(), w.label(), w.kind(), NOT_AVAILABLE, null, null,
                    "This widget has no data source yet.", w.route());
        };
    }

    private Widget margin(WidgetRow w, Scope s) {
        List<BranchSales.Bill> bills = s.bills(s.today(), s.today());
        if (bills.isEmpty()) {
            return money(w, BigDecimal.ZERO);
        }
        Map<UUID, BranchStock.SaleCost> costs = stock.saleCosts(s.tenantId(), bills.stream().map(BranchSales.Bill::invoiceId).toList());
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        int uncosted = 0;
        for (BranchSales.Bill b : bills) {
            BranchStock.SaleCost c = costs.get(b.invoiceId());
            if (c != null && b.lines() > 0 && c.costedLines() >= b.lines()) {
                taxable = taxable.add(b.taxable());
                cost = cost.add(c.cost());
            } else {
                uncosted++;
            }
        }
        if (uncosted == bills.size()) {
            return unavailable(w, "No bill today has a known stock cost yet.");
        }
        return money(w, taxable.subtract(cost));
    }

    private long lowStock(Scope s) {
        long n = 0;
        for (UUID branch : s.usable()) {
            for (ReorderFacts.ItemStock st : reorder.stockAndLevels(s.tenantId(), branch, s.today()).values()) {
                if (st.minQty() != null && st.onHand().compareTo(st.minQty()) <= 0) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Medicines in stock in the person's branches that have not sold there in the last {@code slowDays} days. */
    private long slowMoving(Scope s) {
        LocalDate from = s.today().minusDays(props.slowDays() - 1L);
        Set<UUID> inStock = new HashSet<>();
        Set<UUID> sold = new HashSet<>();
        for (UUID branch : s.usable()) {
            reorder.stockAndLevels(s.tenantId(), branch, s.today()).forEach((item, st) -> {
                if (st.onHand().signum() > 0) {
                    inStock.add(item);
                }
            });
            history.itemSales(s.tenantId(), new SalesHistory.ItemFilter(branch, from, s.today(), null), 0, props.scanLimit())
                    .forEach(r -> sold.add(r.itemId()));
        }
        inStock.removeAll(sold);
        return inStock.size();
    }

    private Widget fastMoving(WidgetRow w, Scope s) {
        Map<UUID, Sold> merged = soldBetween(s, s.today().minusDays(props.fastDays() - 1L), s.today());
        List<Row> rows = merged.values().stream()
                .sorted(Comparator.comparing(Sold::qty).reversed().thenComparing(Sold::name, String.CASE_INSENSITIVE_ORDER))
                .limit(props.listSize()).map(x -> new Row(x.name(), x.qty().stripTrailingZeros().toPlainString())).toList();
        return new Widget(w.code(), w.group(), w.label(), w.kind(), READY, null, rows, null, w.route());
    }

    private Widget branchPerformance(WidgetRow w, Scope s) {
        Map<UUID, BigDecimal> bySales = new HashMap<>();
        for (BranchSales.Bill b : s.bills(s.today().withDayOfMonth(1), s.today())) {
            bySales.merge(b.branchId(), b.total(), BigDecimal::add);
        }
        Map<UUID, String> names = new HashMap<>();
        branches.branches(s.tenantId()).forEach(b -> names.put(b.id(), b.name()));
        List<Row> rows = s.usable().stream()
                .map(id -> new Row(names.getOrDefault(id, ""), money2(bySales.getOrDefault(id, BigDecimal.ZERO))))
                .sorted(Comparator.comparing((Row r) -> new BigDecimal(r.value())).reversed()
                        .thenComparing(Row::label, String.CASE_INSENSITIVE_ORDER))
                .limit(props.listSize()).toList();
        return new Widget(w.code(), w.group(), w.label(), w.kind(), READY, null, rows, null, w.route());
    }

    // ------------------------------------------------------------------ insights (ANX-05)

    private List<Insight> insights(Scope s) {
        List<Insight> out = new ArrayList<>();
        LocalDate today = s.today();
        LocalDate start = today.withDayOfMonth(1);
        LocalDate prevStart = start.minusMonths(1);
        LocalDate prevEnd = prevStart.plusDays(today.getDayOfMonth() - 1L);
        if (prevEnd.isAfter(start.minusDays(1))) {
            prevEnd = start.minusDays(1);
        }
        if (permissions.has("reporting.sales.view")) {
            BigDecimal now = total(s.bills(start, today));
            BigDecimal before = total(s.bills(prevStart, prevEnd));
            Insight trend = trend("SALES_TREND", null, now, before, "/sales/invoices");
            if (trend != null) {
                out.add(trend);
            }
            Map<UUID, Sold> cur = soldBetween(s, start, today);
            Map<UUID, Sold> prev = soldBetween(s, prevStart, prevEnd);
            Insight worst = null;
            Insight best = null;
            BigDecimal worstChange = BigDecimal.ZERO;
            BigDecimal bestChange = BigDecimal.ZERO;
            for (Sold p : prev.values()) {
                Sold c = cur.get(p.itemId());
                BigDecimal nowValue = c == null ? BigDecimal.ZERO : c.taxable();
                Insight i = trend("ITEM_TREND", p.name(), nowValue, p.taxable(), "/sales/invoices");
                if (i == null) {
                    continue;
                }
                BigDecimal change = new BigDecimal(i.params().get("changePct"));
                if (change.signum() < 0 && change.compareTo(worstChange) < 0) {
                    worst = i;
                    worstChange = change;
                } else if (change.signum() > 0 && change.compareTo(bestChange) > 0) {
                    best = i;
                    bestChange = change;
                }
            }
            if (worst != null) {
                out.add(worst);
            }
            if (best != null) {
                out.add(best);
            }
        }
        if (permissions.has("inventory.dashboard.view")) {
            long near = s.onHand().values().stream().mapToLong(BranchStock.Figures::nearExpiryBatches).sum();
            BigDecimal nearValue = s.onHand().values().stream().map(BranchStock.Figures::nearExpiryValue)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (near > 0) {
                out.add(new Insight("NEAR_EXPIRY", "WARN", "/inventory/expiry",
                        Map.of("count", Long.toString(near), "value", money2(nearValue), "days", Integer.toString(stock.nearExpiryDays()))));
            }
            long low = lowStock(s);
            if (low > 0) {
                out.add(new Insight("LOW_STOCK", "WARN", "/inventory/low-stock", Map.of("count", Long.toString(low))));
            }
        }
        return out.size() > props.maxInsights() ? out.subList(0, props.maxInsights()) : out;
    }

    /**
     * A SALES_TREND / ITEM_TREND highlight when {@code now} moved from {@code before} by at least the configured
     * percent and {@code before} is at least the configured base; null otherwise.
     */
    private Insight trend(String code, String item, BigDecimal now, BigDecimal before, String route) {
        if (before.compareTo(props.insightMinBase()) < 0 || before.signum() <= 0) {
            return null;
        }
        BigDecimal change = now.subtract(before).multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP);
        if (change.abs().compareTo(BigDecimal.valueOf(props.insightMinChangePercent())) < 0) {
            return null;
        }
        Map<String, String> params = new LinkedHashMap<>();
        if (item != null) {
            params.put("item", item);
        }
        params.put("changePct", change.toPlainString());
        params.put("now", money2(now));
        params.put("before", money2(before));
        return new Insight(code, change.signum() < 0 ? "WARN" : "GOOD", route, params);
    }

    // ------------------------------------------------------------------ helpers

    private record Sold(UUID itemId, String name, BigDecimal qty, BigDecimal taxable) {
    }

    private Map<UUID, Sold> soldBetween(Scope s, LocalDate from, LocalDate to) {
        Map<UUID, Sold> merged = new HashMap<>();
        for (UUID branch : s.usable()) {
            for (SalesHistory.ItemSalesRow r : history.itemSales(s.tenantId(),
                    new SalesHistory.ItemFilter(branch, from, to, null), 0, props.scanLimit())) {
                merged.merge(r.itemId(), new Sold(r.itemId(), r.itemName(), r.qty(), r.taxable()),
                        (a, b) -> new Sold(a.itemId(), a.name(), a.qty().add(b.qty()), a.taxable().add(b.taxable())));
            }
        }
        return merged;
    }

    private static BigDecimal total(List<BranchSales.Bill> bills) {
        return bills.stream().map(BranchSales.Bill::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Set<UUID> usable(UUID tenantId, UUID userId) {
        List<UUID> all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return new java.util.LinkedHashSet<>(access.usable(tenantId, userId, all));
    }

    private static Widget money(WidgetRow w, BigDecimal value) {
        return new Widget(w.code(), w.group(), w.label(), w.kind(), READY, money2(value), null, null, w.route());
    }

    private static Widget count(WidgetRow w, long value) {
        return new Widget(w.code(), w.group(), w.label(), w.kind(), READY, Long.toString(value), null, null, w.route());
    }

    private static Widget unavailable(WidgetRow w, String reason) {
        return new Widget(w.code(), w.group(), w.label(), w.kind(), NOT_AVAILABLE, null, null, reason, w.route());
    }

    private static String money2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** What one request reads: the person's branches, and the bills and stock read once however many widgets use them. */
    private final class Scope {
        private final UUID tenantId;
        private final LocalDate today;
        private final Set<UUID> usable;
        private final Map<String, List<BranchSales.Bill>> billCache = new HashMap<>();
        private Map<UUID, BranchStock.Figures> onHand;

        Scope(UUID tenantId, LocalDate today, Set<UUID> usable) {
            this.tenantId = tenantId;
            this.today = today;
            this.usable = usable;
        }

        UUID tenantId() {
            return tenantId;
        }

        LocalDate today() {
            return today;
        }

        Set<UUID> usable() {
            return usable;
        }

        List<BranchSales.Bill> bills(LocalDate from, LocalDate to) {
            return billCache.computeIfAbsent(from + "/" + to,
                    k -> sales.posted(tenantId, from, to).stream().filter(b -> usable.contains(b.branchId())).toList());
        }

        Map<UUID, BranchStock.Figures> onHand() {
            if (onHand == null) {
                Map<UUID, BranchStock.Figures> all = stock.byBranch(tenantId);
                onHand = new HashMap<>();
                all.forEach((id, f) -> {
                    if (usable.contains(id)) {
                        onHand.put(id, f);
                    }
                });
            }
            return onHand;
        }
    }
}
