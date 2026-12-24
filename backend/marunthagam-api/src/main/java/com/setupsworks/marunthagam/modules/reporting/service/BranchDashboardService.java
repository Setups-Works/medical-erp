package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.sales.api.BranchSales;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Branch dashboard (/dashboard/branches, DSH-06, RPT-10, MKT-10): the branches the person may use, side by side,
 * with one consolidated total.
 * <ul>
 * <li>Sales and bills: POSTED invoices dated in the period, before returns.</li>
 * <li>Margin: value before GST less the cost of the batches sold (landed cost, else purchase rate), over the bills whose
 * cost is fully known. The other bills are counted in {@code uncostedBills} and never treated as pure profit.</li>
 * <li>Stock and expiry: what is on hand now (not on the period's last day), at batch cost.</li>
 * </ul>
 */
@Service
@EnableConfigurationProperties(BranchReportProperties.class)
public class BranchDashboardService {

    public static final String VIEW = "reporting.branch.view";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final BranchSales sales;
    private final BranchStock stock;
    private final BranchDirectory branches;
    private final BranchAccess access;
    private final PermissionChecker permissions;
    private final BranchReportProperties properties;
    private final Clock clock;

    BranchDashboardService(BranchSales sales, BranchStock stock, BranchDirectory branches, BranchAccess access,
            PermissionChecker permissions, BranchReportProperties properties, Clock clock) {
        this.sales = sales;
        this.stock = stock;
        this.branches = branches;
        this.access = access;
        this.permissions = permissions;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Money is 2 dp decimal text. {@code margin} and {@code marginPct} are null when no bill of the row has a known
     * cost. {@code salesSharePct} is this row's part of the total sales.
     */
    @Schema(name = "BranchFigures")
    public record BranchRow(UUID branchId, String name, boolean headOffice, long bills, String sales,
            String salesSharePct, String margin, String marginPct, long uncostedBills, String stockValue,
            long nearExpiryBatches, String nearExpiryValue, long expiredBatches, String expiredValue) {
    }

    /** {@code total} is the same figures over all listed branches (its {@code branchId} is null). */
    public record BranchDashboard(LocalDate from, LocalDate to, int nearExpiryDays, int maxRangeDays,
            List<BranchRow> branches, BranchRow total) {
    }

    private static final class Sum {
        long bills;
        long uncosted;
        long nearBatches;
        long expiredBatches;
        BigDecimal sales = BigDecimal.ZERO;
        BigDecimal costedTaxable = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal stockValue = BigDecimal.ZERO;
        BigDecimal nearValue = BigDecimal.ZERO;
        BigDecimal expiredValue = BigDecimal.ZERO;

        void add(Sum o) {
            bills += o.bills;
            uncosted += o.uncosted;
            nearBatches += o.nearBatches;
            expiredBatches += o.expiredBatches;
            sales = sales.add(o.sales);
            costedTaxable = costedTaxable.add(o.costedTaxable);
            cost = cost.add(o.cost);
            stockValue = stockValue.add(o.stockValue);
            nearValue = nearValue.add(o.nearValue);
            expiredValue = expiredValue.add(o.expiredValue);
        }
    }

    @Transactional(readOnly = true)
    public BranchDashboard get(LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        if (start.isAfter(end)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
        if (ChronoUnit.DAYS.between(start, end) >= properties.maxRangeDays()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_TOO_LARGE",
                    "Choose a period of at most " + properties.maxRangeDays() + " days.");
        }

        List<BranchDirectory.BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = access.usable(tenantId, TenantContext.userId().orElseThrow(),
                all.stream().map(BranchDirectory.BranchSummary::id).toList());

        List<BranchSales.Bill> bills = sales.posted(tenantId, start, end).stream()
                .filter(b -> usable.contains(b.branchId())).toList();
        Map<UUID, BranchStock.SaleCost> costs = stock.saleCosts(tenantId,
                bills.stream().map(BranchSales.Bill::invoiceId).toList());
        Map<UUID, BranchStock.Figures> onHand = stock.byBranch(tenantId);

        Map<UUID, Sum> sums = new java.util.HashMap<>();
        for (BranchSales.Bill bill : bills) {
            Sum s = sums.computeIfAbsent(bill.branchId(), k -> new Sum());
            s.bills++;
            s.sales = s.sales.add(bill.total());
            BranchStock.SaleCost cost = costs.get(bill.invoiceId());
            if (cost != null && bill.lines() > 0 && cost.costedLines() >= bill.lines()) {
                s.costedTaxable = s.costedTaxable.add(bill.taxable());
                s.cost = s.cost.add(cost.cost());
            } else {
                s.uncosted++;
            }
        }

        Sum total = new Sum();
        List<BranchDirectory.BranchSummary> listed = all.stream().filter(b -> usable.contains(b.id())).toList();
        for (BranchDirectory.BranchSummary b : listed) {
            Sum s = sums.computeIfAbsent(b.id(), k -> new Sum());
            BranchStock.Figures f = onHand.get(b.id());
            if (f != null) {
                s.stockValue = f.stockValue();
                s.nearBatches = f.nearExpiryBatches();
                s.nearValue = f.nearExpiryValue();
                s.expiredBatches = f.expiredBatches();
                s.expiredValue = f.expiredValue();
            }
            total.add(s);
        }

        List<BranchRow> rows = new ArrayList<>(listed.stream()
                .map(b -> row(b.id(), b.name(), b.headOffice(), sums.get(b.id()), total.sales)).toList());
        rows.sort(Comparator.comparing((BranchRow r) -> new BigDecimal(r.sales())).reversed()
                .thenComparing(BranchRow::name, String.CASE_INSENSITIVE_ORDER));
        return new BranchDashboard(start, end, stock.nearExpiryDays(), properties.maxRangeDays(), rows,
                row(null, "All branches", false, total, total.sales));
    }

    private static BranchRow row(UUID id, String name, boolean headOffice, Sum s, BigDecimal allSales) {
        boolean known = s.bills > s.uncosted;
        BigDecimal margin = s.costedTaxable.subtract(s.cost);
        return new BranchRow(id, name, headOffice, s.bills, money(s.sales), pct(s.sales, allSales),
                known ? money(margin) : null, known ? pct(margin, s.costedTaxable) : null, s.uncosted,
                money(s.stockValue), s.nearBatches, money(s.nearValue), s.expiredBatches, money(s.expiredValue));
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String pct(BigDecimal part, BigDecimal whole) {
        if (whole.signum() == 0) {
            return "0.00";
        }
        return part.multiply(HUNDRED).divide(whole, 2, RoundingMode.HALF_UP).toPlainString();
    }
}
