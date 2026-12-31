package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Expected money in and out by week (ACX-18): open invoices and bills by due date, post-dated cheques and usual expenses. */
@Service
public class CashForecastService {

    @Schema(name = "CashForecastWeek")
    public record Week(LocalDate from, LocalDate to, String receipts, String chequesIn, String payments, String chequesOut, String expenses, String net,
            String running) {
    }

    @Schema(name = "CashForecast")
    public record Forecast(LocalDate asOn, List<Week> weeks, List<String> notes) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final CustomerOutstandingService customers;
    private final SupplierOutstandingService suppliers;
    private final PermissionChecker permissions;
    private final Clock clock;

    CashForecastService(JdbcTemplate jdbc, CustomerOutstandingService customers, SupplierOutstandingService suppliers, PermissionChecker permissions, Clock clock) {
        this.jdbc = jdbc;
        this.customers = customers;
        this.suppliers = suppliers;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Forecast forecast(int weeks) {
        permissions.require("accounting.books.view");
        if (weeks < 1 || weeks > 26) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_FORECAST_WEEKS", "Choose between 1 and 26 weeks.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        BigDecimal[][] sums = new BigDecimal[4][weeks];
        for (BigDecimal[] row : sums) {
            Arrays.fill(row, BigDecimal.ZERO);
        }
        for (UUID id : jdbc.queryForList("select distinct party_id from sales_invoice where tenant_id = ? and status = 'POSTED' and party_id is not null", UUID.class, tenantId)) {
            customers.compute(id, null, null, 0, Integer.MAX_VALUE).invoices()
                    .forEach(i -> add(sums[0], today, i.dueDate() == null ? i.docDate() : i.dueDate(), new BigDecimal(i.openAmount())));
        }
        cheques(sums[1], today, "customer_receipt", tenantId);
        for (UUID id : jdbc.queryForList("select distinct party_id from purchase_invoice where tenant_id = ? and status = 'POSTED'", UUID.class, tenantId)) {
            suppliers.compute(id, null, null, 0, Integer.MAX_VALUE).bills()
                    .forEach(b -> add(sums[2], today, b.dueDate() == null ? b.docDate() : b.dueDate(), new BigDecimal(b.openAmount())));
        }
        cheques(sums[3], today, "supplier_payment", tenantId);
        // Usual spending: the last 12 weeks of expense entries, without purchases and depreciation.
        BigDecimal spent = jdbc.queryForObject("""
                select coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end), 0)
                  from voucher v
                  join voucher_entry e on e.voucher_id = v.id and e.tenant_id = v.tenant_id
                  join ledger_account a on a.id = e.ledger_id and a.tenant_id = e.tenant_id
                 where v.tenant_id = ? and v.voucher_date > ? and v.voucher_date <= ? and a.kind = 'EXPENSE'
                   and coalesce(a.system_code, '') not in ('PURCHASE', 'DEPRECIATION')""", BigDecimal.class, tenantId,
                Date.valueOf(today.minusWeeks(12)), Date.valueOf(today));
        BigDecimal expense = spent.max(BigDecimal.ZERO).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        List<Week> result = new ArrayList<>();
        BigDecimal running = BigDecimal.ZERO;
        for (int w = 0; w < weeks; w++) {
            BigDecimal net = sums[0][w].add(sums[1][w]).subtract(sums[2][w]).subtract(sums[3][w]).subtract(expense);
            running = running.add(net);
            result.add(new Week(today.plusWeeks(w), today.plusWeeks(w + 1L).minusDays(1), text(sums[0][w]), text(sums[1][w]), text(sums[2][w]),
                    text(sums[3][w]), text(expense), text(net), text(running)));
        }
        return new Forecast(today, result, List.of("Overdue amounts are counted in the first week.",
                "Expenses are the weekly average of the last 12 weeks.", "An estimate: it assumes everyone pays on the due date."));
    }

    private void cheques(BigDecimal[] row, LocalDate today, String table, UUID tenantId) {
        // The table name is one of the two constants above, never input.
        jdbc.query("select cheque_date, amount from " + table + " where tenant_id = ? and is_pdc and status = 'RECORDED'",
                rs -> {
                    add(row, today, rs.getDate(1) == null ? today : rs.getDate(1).toLocalDate(), rs.getBigDecimal(2));
                }, tenantId);
    }

    private static void add(BigDecimal[] row, LocalDate today, LocalDate due, BigDecimal amount) {
        long week = Math.max(0, ChronoUnit.DAYS.between(today, due)) / 7;
        if (week < row.length) {
            row[(int) week] = row[(int) week].add(amount);
        }
    }

    private static String text(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
