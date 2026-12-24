package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.DayReturns;
import com.setupsworks.marunthagam.modules.sales.repository.RetailDayQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Retail dashboard (/dashboard/retail, DSH-02): today's (India date) posted retail bills of the branches the person
 * works at. A day without bills is a real zero. Counter sales is what was billed; returns are shown on their own tile.
 */
@Service
public class RetailDashboardService {

    public static final String VIEW = "sales.dashboard.view";

    public static final String READY = "READY";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final PermissionChecker permissions;

    private final RetailDayQueries queries;

    private final DayReturns returns;

    private final BranchDirectory branches;

    private final BranchAccess access;

    private final SalesProperties properties;

    private final Clock clock;

    RetailDashboardService(PermissionChecker permissions, RetailDayQueries queries, DayReturns returns,
            BranchDirectory branches, BranchAccess access, SalesProperties properties, Clock clock) {
        this.permissions = permissions;
        this.queries = queries;
        this.returns = returns;
        this.branches = branches;
        this.access = access;
        this.properties = properties;
        this.clock = clock;
    }

    /** One named amount inside a tile (a payment mode or a medicine). */
    public record RetailPart(String label, String value) {
    }

    /**
     * One headline figure. {@code value} is a decimal string (never a JSON number): money for MONEY, a whole number for
     * COUNT, and for TOP the best seller's name (null when nothing sold). {@code count} is the documents behind it.
     */
    public record RetailTile(String key, String status, String kind, String value, Long count, List<RetailPart> parts) {
    }

    public record RetailDashboard(LocalDate date, List<RetailTile> tiles) {
    }

    @Transactional(readOnly = true)
    public RetailDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = access.usable(tenantId, TenantContext.userId().orElseThrow(), all);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));

        RetailDayQueries.Bills bills = mine.isEmpty() ? new RetailDayQueries.Bills(0, BigDecimal.ZERO)
                : queries.bills(tenantId, mine, today);
        List<RetailDayQueries.Amount> collected = mine.isEmpty() ? List.of() : queries.collections(tenantId, mine, today);
        List<RetailDayQueries.Amount> top = mine.isEmpty() ? List.of()
                : queries.topItems(tenantId, mine, today, properties.dashboardTopItems());
        DayReturns.Posted returned = returns.posted(tenantId, mine, today);
        BigDecimal collectedTotal = collected.stream().map(RetailDayQueries.Amount::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new RetailDashboard(today, List.of(
                tile("COUNTER_SALES", "MONEY", money(bills.total()), bills.count(), List.of()),
                tile("BILLS_TODAY", "COUNT", Long.toString(bills.count()), bills.count(), List.of()),
                tile("COLLECTIONS_BY_MODE", "MONEY", money(collectedTotal), null, parts(collected)),
                tile("RETURNS", "MONEY", money(returned.total()), returned.count(), List.of()),
                tile("TOP_ITEMS", "TOP", top.isEmpty() ? null : top.getFirst().label(), null, parts(top))));
    }

    private static RetailTile tile(String key, String kind, String value, Long count, List<RetailPart> parts) {
        return new RetailTile(key, READY, kind, value, count, parts);
    }

    private static List<RetailPart> parts(List<RetailDayQueries.Amount> amounts) {
        return amounts.stream().map(a -> new RetailPart(a.label(), money(a.amount()))).toList();
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
