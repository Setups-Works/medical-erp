package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.money.CreditRules.Status;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.modules.reporting.service.CreditListService.Figures;
import com.setupsworks.marunthagam.modules.sales.api.DashboardCount;
import com.setupsworks.marunthagam.modules.sales.api.DispatchCounts;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleOrderCounts;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleSalesFigures;
import com.setupsworks.marunthagam.modules.sales.api.WholesaleSalesFigures.SalesmanSales;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Wholesale dashboard (/dashboard/wholesale, DSH-03). It lives in reporting because it composes several modules and
 * sales must not depend on reporting.
 * <ul>
 * <li>Sales today, bills today, sales this month, top customers and salesman performance: POSTED wholesale invoices
 * (cancelled and draft left out, retail left out, before returns), business day in India time, from
 * {@link WholesaleSalesFigures}. A bill counts for the salesman set up on its customer (the invoice has no salesman
 * column yet); customers without one are the Unassigned row; the top 5 salesmen are listed and the rest are one
 * Others row (mine, decided by the AI).</li>
 * <li>Receivables, overdue, ageing, top debtors and credit-limit breaches: the credit list's figures
 * ({@link CreditListService#allFigures}, set-based) so they equal the Customer outstanding and Credit limits pages:
 * invoices less credit notes and receipts, a customer we owe counts as 0. Needs {@code party.outstanding.view} on top
 * of the dashboard permission; without it those sections and tiles are left out ({@code showReceivables},
 * {@code showCreditBreaches} false).</li>
 * <li>Orders by status and Dispatch: filled from {@link WholesaleOrderCounts} / {@link DispatchCounts} when the order
 * and dispatch modules provide them; today none does, so the tiles are NOT_AVAILABLE and name the missing pages.</li>
 * </ul>
 * Nothing is shown as 0 that was never measured.
 */
@Service
public class WholesaleDashboardService {

    public static final String VIEW = "sales.wholesale.view";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int TOP = 5;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final WholesaleSalesFigures sales;
    private final CreditListService credit;
    private final ObjectProvider<WholesaleOrderCounts> orders;
    private final ObjectProvider<DispatchCounts> dispatch;
    private final PermissionChecker permissions;
    private final Clock clock;

    WholesaleDashboardService(WholesaleSalesFigures sales, CreditListService credit,
            ObjectProvider<WholesaleOrderCounts> orders, ObjectProvider<DispatchCounts> dispatch,
            PermissionChecker permissions, Clock clock) {
        this.sales = sales;
        this.credit = credit;
        this.orders = orders;
        this.dispatch = dispatch;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** {@code status} READY has a decimal-string {@code value}; NOT_AVAILABLE has a {@code reason} instead. */
    public record WholesaleTile(String key, String status, String value, String reason) {
    }

    public record WholesaleCustomer(UUID partyId, String name, long invoices, String total) {
    }

    /** One age bucket of what customers owe ({@code label} as on the Customer outstanding page). */
    @Schema(name = "WholesaleAgeingBucket")
    public record AgeingBucket(String label, Integer fromDays, Integer toDays, String amount) {
    }

    @Schema(name = "WholesaleDebtor")
    public record Debtor(UUID customerId, String name, String outstanding, String overdue) {
    }

    /** {@code total} is what customers owe, {@code overdue} the part past its due date (customers with credit days). */
    @Schema(name = "WholesaleReceivables")
    public record Receivables(String total, String overdue, long customers, List<AgeingBucket> ageing,
            List<Debtor> topDebtors) {
    }

    @Schema(name = "WholesaleCreditBreach")
    public record CreditBreach(UUID customerId, String name, String creditLimit, String outstanding, String overBy) {
    }

    @Schema(name = "WholesaleCreditBreaches")
    public record CreditBreaches(long overLimit, long nearLimit, List<CreditBreach> top) {
    }

    /** {@code kind}: SALESMAN (named), OTHERS (the rest of the named ones) or UNASSIGNED; {@code sharePct} of this month's sales. */
    @Schema(name = "WholesaleSalesmanRow")
    public record SalesmanRow(String kind, UUID salesmanId, String name, long invoices, String total, String sharePct) {
    }

    @Schema(name = "WholesaleCount")
    public record Count(String code, String label, long count) {
    }

    public record WholesaleDashboard(List<WholesaleTile> tiles, List<WholesaleCustomer> topCustomers,
            boolean showReceivables, boolean showCreditBreaches, Receivables receivables, CreditBreaches creditBreaches,
            List<SalesmanRow> salesmen, List<Count> orderStatuses, List<Count> dispatchStages) {
    }

    @Transactional(readOnly = true)
    public WholesaleDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate monthStart = today.withDayOfMonth(1);
        var day = sales.totals(tenantId, today, today);
        var month = sales.totals(tenantId, monthStart, today);
        List<SalesmanSales> bySalesman = sales.bySalesman(tenantId, monthStart, today);
        List<SalesmanRow> salesmen = salesmen(bySalesman, month.total());
        long namedBilling = bySalesman.stream().filter(s -> s.salesmanId() != null).count();

        List<DashboardCount> orderCounts = java.util.Optional.ofNullable(orders.getIfAvailable()).map(o -> o.byStatus(tenantId)).orElse(null);
        List<DashboardCount> dispatchCounts = java.util.Optional.ofNullable(dispatch.getIfAvailable()).map(d -> d.byStage(tenantId, today)).orElse(null);

        boolean outstanding = permissions.has(CreditListService.VIEW);
        Receivables receivables = null;
        CreditBreaches breaches = null;
        if (outstanding) {
            List<Figures> figures = credit.allFigures(tenantId);
            receivables = receivables(figures);
            breaches = breaches(figures);
        }

        List<WholesaleTile> tiles = new ArrayList<>();
        tiles.add(ready("SALES_TODAY", money(day.total())));
        tiles.add(ready("BILLS_TODAY", Long.toString(day.invoices())));
        tiles.add(ready("SALES_THIS_MONTH", money(month.total())));
        tiles.add(orderCounts == null
                ? unavailable("ORDERS_BY_STATUS", "Needs sales orders (the Sales orders page, WHS-01, isn't built yet).")
                : ready("ORDERS_BY_STATUS", Long.toString(orderCounts.stream().mapToLong(DashboardCount::count).sum())));
        tiles.add(dispatchCounts == null
                ? unavailable("DISPATCH", "Needs delivery challans and dispatch (the Challans page DOC-01 and the Dispatch page WHS-05).")
                : ready("DISPATCH", Long.toString(dispatchCounts.stream().mapToLong(DashboardCount::count).sum())));
        if (receivables != null) {
            tiles.add(ready("RECEIVABLES", money(new BigDecimal(receivables.total()))));
            tiles.add(ready("CREDIT_LIMIT_BREACHES", Long.toString(breaches.overLimit())));
        }
        tiles.add(ready("SALESMAN_PERFORMANCE", Long.toString(namedBilling)));
        return new WholesaleDashboard(tiles, sales.topCustomers(tenantId, monthStart, today, TOP).stream()
                .map(c -> new WholesaleCustomer(c.partyId(), c.name(), c.invoices(), money(c.total()))).toList(),
                outstanding, outstanding, receivables, breaches, salesmen, counts(orderCounts), counts(dispatchCounts));
    }

    private static List<Count> counts(List<DashboardCount> counts) {
        return counts == null ? List.of() : counts.stream().map(c -> new Count(c.code(), c.label(), c.count())).toList();
    }

    /** Receivables as the Customer outstanding page counts them (receipts and credit notes taken off). */
    private static Receivables receivables(List<Figures> figures) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal overdue = BigDecimal.ZERO;
        long owing = 0;
        List<SupplierLedgerMaths.Bucket> shape = List.of();
        BigDecimal[] sums = null;
        for (Figures f : figures) {
            if (f.outstanding().signum() <= 0) {
                continue;
            }
            owing++;
            total = total.add(f.outstanding());
            overdue = overdue.add(f.overdue());
            if (!f.buckets().isEmpty()) {
                if (sums == null) {
                    shape = f.buckets();
                    sums = new BigDecimal[shape.size()];
                    java.util.Arrays.fill(sums, BigDecimal.ZERO);
                }
                for (int i = 0; i < sums.length && i < f.buckets().size(); i++) {
                    sums[i] = sums[i].add(f.buckets().get(i).amount());
                }
            }
        }
        List<AgeingBucket> ageing = new ArrayList<>();
        for (int i = 0; sums != null && i < sums.length; i++) {
            var b = shape.get(i);
            ageing.add(new AgeingBucket(b.label(), b.fromDays(), b.toDays(), money4(sums[i])));
        }
        List<Debtor> top = figures.stream().filter(f -> f.outstanding().signum() > 0)
                .sorted(Comparator.comparing(Figures::outstanding).reversed()
                        .thenComparing(f -> f.customer().name().toLowerCase(java.util.Locale.ROOT))
                        .thenComparing(f -> f.customer().id()))
                .limit(TOP).map(f -> new Debtor(f.customer().id(), f.customer().name(), money4(f.outstanding()),
                        money4(f.overdue())))
                .toList();
        return new Receivables(money4(total), money4(overdue), owing, ageing, top);
    }

    private static CreditBreaches breaches(List<Figures> figures) {
        long near = figures.stream().filter(f -> f.status() == Status.NEAR_LIMIT).count();
        List<Figures> over = figures.stream().filter(f -> f.status() == Status.OVER_LIMIT).toList();
        List<CreditBreach> top = over.stream()
                .sorted(Comparator.comparing((Figures f) -> f.outstanding().subtract(f.customer().creditLimit())).reversed()
                        .thenComparing(f -> f.customer().name().toLowerCase(java.util.Locale.ROOT))
                        .thenComparing(f -> f.customer().id()))
                .limit(TOP).map(f -> new CreditBreach(f.customer().id(), f.customer().name(),
                        money4(f.customer().creditLimit()), money4(f.outstanding()),
                        money4(f.outstanding().subtract(f.customer().creditLimit()))))
                .toList();
        return new CreditBreaches(over.size(), near, top);
    }

    /** Named salesmen biggest first (top 5, then Others), Unassigned last. Shares are of the month's total. */
    private static List<SalesmanRow> salesmen(List<SalesmanSales> rows, BigDecimal monthTotal) {
        List<SalesmanRow> out = new ArrayList<>();
        List<SalesmanSales> named = rows.stream().filter(r -> r.salesmanId() != null).toList();
        for (SalesmanSales r : named.subList(0, Math.min(TOP, named.size()))) {
            out.add(new SalesmanRow("SALESMAN", r.salesmanId(), r.name(), r.invoices(), money(r.total()),
                    share(r.total(), monthTotal)));
        }
        if (named.size() > TOP) {
            var rest = named.subList(TOP, named.size());
            BigDecimal sum = rest.stream().map(SalesmanSales::total).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add(new SalesmanRow("OTHERS", null, null, rest.stream().mapToLong(SalesmanSales::invoices).sum(),
                    money(sum), share(sum, monthTotal)));
        }
        rows.stream().filter(r -> r.salesmanId() == null).findFirst().ifPresent(r -> out.add(new SalesmanRow(
                "UNASSIGNED", null, null, r.invoices(), money(r.total()), share(r.total(), monthTotal))));
        return out;
    }

    private static String share(BigDecimal part, BigDecimal whole) {
        return whole.signum() == 0 ? "0.00" : part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String money4(BigDecimal amount) {
        return amount.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static WholesaleTile ready(String key, String value) {
        return new WholesaleTile(key, "READY", value, null);
    }

    private static WholesaleTile unavailable(String key, String reason) {
        return new WholesaleTile(key, "NOT_AVAILABLE", null, reason);
    }
}
