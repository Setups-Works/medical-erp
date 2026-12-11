package com.setupsworks.meno.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.sales.repository.WholesaleDashboardQueries;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Wholesale dashboard (/dashboard/wholesale, DSH-03). Sales today, bills today, sales this month and the top
 * customers come from POSTED wholesale invoices (cancelled ones left out), business day in India time. Orders,
 * dispatch, receivables, credit-limit breaches and salesman performance have no data yet, so those tiles are
 * {@code NOT_AVAILABLE} with no value: nothing is shown as 0 that was never measured.
 */
@Service
public class WholesaleDashboardService {

    public static final String VIEW = "sales.wholesale.view";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int TOP = 5;

    private final WholesaleDashboardQueries queries;
    private final PermissionChecker permissions;
    private final Clock clock;

    WholesaleDashboardService(WholesaleDashboardQueries queries, PermissionChecker permissions, Clock clock) {
        this.queries = queries;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** {@code status} READY has a decimal-string {@code value}; NOT_AVAILABLE has a {@code reason} instead. */
    public record WholesaleTile(String key, String status, String value, String reason) {
    }

    public record WholesaleCustomer(UUID partyId, String name, long invoices, String total) {
    }

    public record WholesaleDashboard(List<WholesaleTile> tiles, List<WholesaleCustomer> topCustomers) {
    }

    @Transactional(readOnly = true)
    public WholesaleDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate monthStart = today.withDayOfMonth(1);
        var day = queries.totals(tenantId, today, today);
        var month = queries.totals(tenantId, monthStart, today);
        List<WholesaleTile> tiles = List.of(
                ready("SALES_TODAY", money(day.total())),
                ready("BILLS_TODAY", Long.toString(day.invoices())),
                ready("SALES_THIS_MONTH", money(month.total())),
                unavailable("ORDERS_BY_STATUS", "Needs sales orders (not built yet)."),
                unavailable("DISPATCH", "Needs dispatch (not built yet)."),
                unavailable("RECEIVABLES", "Needs payments received against bills (not built yet)."),
                unavailable("CREDIT_LIMIT_BREACHES", "Needs outstanding balances (not built yet)."),
                unavailable("SALESMAN_PERFORMANCE", "Bills don't record a salesman yet."));
        return new WholesaleDashboard(tiles, queries.topCustomers(tenantId, monthStart, today, TOP).stream()
                .map(c -> new WholesaleCustomer(c.partyId(), c.name(), c.invoices(), money(c.total()))).toList());
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static WholesaleTile ready(String key, String value) {
        return new WholesaleTile(key, "READY", value, null);
    }

    private static WholesaleTile unavailable(String key, String reason) {
        return new WholesaleTile(key, "NOT_AVAILABLE", null, reason);
    }
}
