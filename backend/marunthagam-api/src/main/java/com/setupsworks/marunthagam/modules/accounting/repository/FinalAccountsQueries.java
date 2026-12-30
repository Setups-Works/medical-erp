package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads for the final accounts (ACX-07): every ledger with its group, its closing balance and its movement in a period, and the stock on hand valued at cost. Dr positive. Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class FinalAccountsQueries {

    /** {@code nature}: the group's (ASSET, LIABILITY, EQUITY, INCOME, EXPENSE), else the ledger's own kind; {@code closing}: opening plus every entry up to the end date; {@code movement}: the entries of the period. */
    public record LedgerFacts(UUID id, String code, String name, String groupCode, String groupName, UUID groupId, String nature, boolean affectsGrossProfit, BigDecimal closing, BigDecimal movement) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    FinalAccountsQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<LedgerFacts> ledgers(UUID tenantId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select a.id, a.code, a.name, g.system_code, g.name, g.id, coalesce(g.nature, a.kind), coalesce(g.affects_gross_profit, false),
                       coalesce(case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance end, 0)
                         + coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date <= :to), 0) as closing,
                       coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date between :from and :to), 0) as movement
                  from ledger_account a
                  left join ledger_group g on g.id = a.group_id and g.tenant_id = a.tenant_id
                  left join voucher_entry e on e.ledger_id = a.id and e.tenant_id = a.tenant_id
                  left join voucher v on v.id = e.voucher_id and v.tenant_id = e.tenant_id
                 where a.tenant_id = :tenantId
                 group by a.id, a.code, a.name, a.opening_side, a.opening_balance, g.id, g.system_code, g.name, g.nature, g.affects_gross_profit, a.kind
                 order by coalesce(g.nature, a.kind), g.name nulls last, lower(a.name)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                (rs, n) -> new LedgerFacts(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getBoolean(8), rs.getBigDecimal(9), rs.getBigDecimal(10)));
    }

    /** The start of the latest financial year that began on or before the day (any company), so a default period follows the business's own year. */
    public java.util.Optional<LocalDate> financialYearStart(UUID tenantId, LocalDate day) {
        return java.util.Optional.ofNullable(jdbc.query("select max(start_date) from financial_year where tenant_id = :tenantId and start_date <= :day", new MapSqlParameterSource("tenantId", tenantId).addValue("day", Date.valueOf(day)),
                rs -> rs.next() && rs.getDate(1) != null ? rs.getDate(1).toLocalDate() : null));
    }

    /** The date of the first voucher, or null when there is none. */
    public LocalDate firstVoucherDate(UUID tenantId) {
        return jdbc.query("select min(voucher_date) from voucher where tenant_id = :tenantId", new MapSqlParameterSource("tenantId", tenantId), rs -> rs.next() && rs.getDate(1) != null ? rs.getDate(1).toLocalDate() : null);
    }

    /** Stock on hand before {@code endExclusive} (every branch), by the business's valuation method ({@code stock_unit_cost}); a batch with no cost counts as 0. */
    public BigDecimal stockValue(UUID tenantId, Instant endExclusive) {
        BigDecimal v = jdbc.queryForObject("""
                select coalesce(sum(qty * cost), 0) from (
                    select sum(m.qty_change) as qty, coalesce(uc.unit_cost, 0) as cost
                      from inventory_movement m join stock_unit_cost(:tenantId, :end) uc on uc.batch_id = m.batch_id
                     where m.tenant_id = :tenantId and m.occurred_at < :end
                     group by m.batch_id, uc.unit_cost
                    having sum(m.qty_change) > 0) s""", new MapSqlParameterSource("tenantId", tenantId).addValue("end", Timestamp.from(endExclusive)), BigDecimal.class);
        return v == null ? BigDecimal.ZERO : v;
    }
}
