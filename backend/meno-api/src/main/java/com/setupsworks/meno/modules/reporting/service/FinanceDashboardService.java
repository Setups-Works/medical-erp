package com.setupsworks.meno.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.modules.accounting.api.CashPosition;
import com.setupsworks.meno.modules.accounting.api.ExpenseTotals;
import com.setupsworks.meno.modules.party.api.OpeningBalances;
import com.setupsworks.meno.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.meno.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Financial dashboard (/dashboard/finance, DSH-05). This month's sales, purchases and the tax on each come from
 * POSTED invoices (India time), before returns; opening balances come from the parties. Expenses are this month's entries in the books. Cash, bank, what is owed
 * now and the net GST liability have no data or no confirmed rule yet, so those tiles are
 * {@code NOT_AVAILABLE} with no value: nothing is netted off or shown as 0 that was never measured.
 */
@Service
public class FinanceDashboardService {

    public static final String VIEW = "finance.reports.view";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final SalesFinanceTotals sales;
    private final PurchaseFinanceTotals purchases;
    private final OpeningBalances openings;
    private final ExpenseTotals expenses;
    private final CashPosition cash;
    private final PermissionChecker permissions;
    private final Clock clock;

    FinanceDashboardService(SalesFinanceTotals sales, PurchaseFinanceTotals purchases, OpeningBalances openings,
            ExpenseTotals expenses, CashPosition cash, PermissionChecker permissions, Clock clock) {
        this.sales = sales;
        this.purchases = purchases;
        this.openings = openings;
        this.expenses = expenses;
        this.cash = cash;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** {@code status} READY has a decimal-string {@code value}; NOT_AVAILABLE has a {@code reason} instead. */
    public record FinanceTile(String key, String status, String value, String reason) {
    }

    public record FinancePaymentMode(String paymentMode, long invoices, String total) {
    }

    public record FinanceDashboard(LocalDate from, LocalDate to, List<FinanceTile> tiles,
            List<FinancePaymentMode> salesByPaymentMode) {
    }

    @Transactional(readOnly = true)
    public FinanceDashboard get() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate from = today.withDayOfMonth(1);
        var sold = sales.totals(tenantId, from, today);
        var bought = purchases.totals(tenantId, from, today);
        var opening = openings.openingTotals(tenantId);
        var money = cash.balances(tenantId, today);
        List<FinanceTile> tiles = List.of(
                ready("SALES_THIS_MONTH", sold.total()),
                ready("PURCHASES_THIS_MONTH", bought.total()),
                ready("GST_ON_SALES", sold.tax()),
                ready("GST_ON_PURCHASES", bought.tax()),
                ready("OPENING_DUE_TO_YOU", opening.debit()),
                ready("OPENING_YOU_OWE", opening.credit()),
                ready("EXPENSES", expenses.expenses(tenantId, from, today)),
                ready("CASH", money.cash()),
                ready("BANK", money.bank()),
                unavailable("RECEIVABLES", "Needs payments received against bills (not built yet)."),
                unavailable("PAYABLES", "Needs payments made to suppliers (not built yet)."),
                unavailable("GST_LIABILITY", "Needs the GST set-off rules (not built yet)."));
        return new FinanceDashboard(from, today, tiles, sales.byPaymentMode(tenantId, from, today).stream()
                .map(m -> new FinancePaymentMode(m.paymentMode(), m.invoices(), money(m.total()))).toList());
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static FinanceTile ready(String key, BigDecimal value) {
        return new FinanceTile(key, "READY", money(value), null);
    }

    private static FinanceTile unavailable(String key, String reason) {
        return new FinanceTile(key, "NOT_AVAILABLE", null, reason);
    }
}
