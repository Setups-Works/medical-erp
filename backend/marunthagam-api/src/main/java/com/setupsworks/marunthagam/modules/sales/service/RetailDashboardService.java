package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.api.DayReturns;
import com.setupsworks.marunthagam.modules.sales.dto.response.RetailDashboardResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RetailPartResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RetailTileResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.RetailDayRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Retail dashboard (/dashboard/retail, DSH-02): today's (India date) posted retail bills of the branches the person
 * works at. A day without bills is a real zero. Counter sales is what was billed; returns are shown on their own tile.
 */
@Service
public class RetailDashboardService {

    public static final String READY = "READY";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final RetailDayRepository days;

    private final DayReturns returns;

    private final BranchDirectory branches;

    private final BranchAccess access;

    private final SalesProperties properties;

    private final Clock clock;

    RetailDashboardService(RetailDayRepository days, DayReturns returns,
            BranchDirectory branches, BranchAccess access, SalesProperties properties, Clock clock) {
        this.days = days;
        this.returns = returns;
        this.branches = branches;
        this.access = access;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RetailDashboardResponse get() {
        UUID tenantId = TenantContext.requireTenantId();
        List<UUID> all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = access.usable(tenantId, TenantContext.userId().orElseThrow(), all);
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));

        RetailDayRepository.Bills bills = mine.isEmpty() ? null : days.countBills(tenantId, mine, today);
        long billCount = bills == null ? 0 : bills.getCount();
        BigDecimal billTotal = bills == null ? BigDecimal.ZERO : bills.getTotal();
        List<RetailDayRepository.Amount> collected = mine.isEmpty() ? List.of() : days.findCollections(tenantId, mine, today);
        List<RetailDayRepository.Amount> top = mine.isEmpty() ? List.of()
                : days.findTopItems(tenantId, mine, today, properties.dashboardTopItems());
        DayReturns.Posted returned = returns.posted(tenantId, mine, today);
        BigDecimal collectedTotal = collected.stream().map(RetailDayRepository.Amount::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new RetailDashboardResponse(today, List.of(
                tile("COUNTER_SALES", "MONEY", money(billTotal), billCount, List.of()),
                tile("BILLS_TODAY", "COUNT", Long.toString(billCount), billCount, List.of()),
                tile("COLLECTIONS_BY_MODE", "MONEY", money(collectedTotal), null, parts(collected)),
                tile("RETURNS", "MONEY", money(returned.total()), returned.count(), List.of()),
                tile("TOP_ITEMS", "TOP", top.isEmpty() ? null : top.getFirst().getLabel(), null, parts(top))));
    }

    private static RetailTileResponse tile(String key, String kind, String value, Long count, List<RetailPartResponse> parts) {
        return new RetailTileResponse(key, READY, kind, value, count, parts);
    }

    private static List<RetailPartResponse> parts(List<RetailDayRepository.Amount> amounts) {
        return amounts.stream().map(a -> new RetailPartResponse(a.getLabel(), money(a.getAmount()))).toList();
    }

    private static String money(BigDecimal value) {
        return SalesText.amount(value);
    }
}
