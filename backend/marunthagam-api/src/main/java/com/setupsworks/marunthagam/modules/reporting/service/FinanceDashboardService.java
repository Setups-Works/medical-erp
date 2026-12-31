package com.setupsworks.marunthagam.modules.reporting.service;

import com.setupsworks.marunthagam.modules.reporting.repository.GstSetOffRuleStore;
import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import com.setupsworks.marunthagam.common.money.GstSetOff;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.api.CashPosition;
import com.setupsworks.marunthagam.modules.accounting.api.ExpenseTotals;
import com.setupsworks.marunthagam.modules.party.api.OpeningBalances;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseFinanceTotals;
import com.setupsworks.marunthagam.modules.sales.api.SalesFinanceTotals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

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
    private final PartyDirectory parties;
    private final SupplierOutstandingService suppliers;
    private final GstSetOffRuleStore setOff;
    private final CustomerOutstandingService customers;

    FinanceDashboardService(SalesFinanceTotals sales, PurchaseFinanceTotals purchases, OpeningBalances openings,
            ExpenseTotals expenses, CashPosition cash, PermissionChecker permissions, Clock clock,
            PartyDirectory parties, SupplierOutstandingService suppliers, GstSetOffRuleStore setOff,
            CustomerOutstandingService customers) {
        this.customers = customers;
        this.parties = parties;
        this.suppliers = suppliers;
        this.setOff = setOff;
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
                ready("RECEIVABLES", receivables(tenantId)),
                ready("PAYABLES", payables(tenantId)),
                ready("GST_LIABILITY", GstSetOff.payable(sales.taxByHead(tenantId, from, today),
                        purchases.taxByHead(tenantId, from, today), setOff.rulesOn(today))));
        return new FinanceDashboard(from, today, tiles, sales.byPaymentMode(tenantId, from, today).stream()
                .map(m -> new FinancePaymentMode(m.paymentMode(), m.invoices(), money(m.total()))).toList());
    }

    /** What is owed to suppliers: the same balance as each Supplier outstanding page; advances are not netted off. */
    BigDecimal payables(UUID tenantId) {
        BigDecimal owed = BigDecimal.ZERO;
        for (var p : parties.all(tenantId)) {
            if (p.supplier()) {
                var totals = suppliers.compute(p.id(), null, null, 0, 1).totals();
                if ("CR".equals(totals.outstandingSide())) {
                    owed = owed.add(new BigDecimal(totals.outstanding()));
                }
            }
        }
        return owed;
    }

    /** What customers owe: the same balance as each Customer outstanding page; advances are not netted off. */
    BigDecimal receivables(UUID tenantId) {
        BigDecimal due = BigDecimal.ZERO;
        for (var p : parties.all(tenantId)) {
            if (!p.supplier()) {
                var totals = customers.compute(p.id(), null, null, 0, 1).totals();
                if ("DR".equals(totals.outstandingSide())) {
                    due = due.add(new BigDecimal(totals.outstanding()));
                }
            }
        }
        return due;
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static FinanceTile ready(String key, BigDecimal value) {
        return new FinanceTile(key, "READY", money(value), null);
    }
}
