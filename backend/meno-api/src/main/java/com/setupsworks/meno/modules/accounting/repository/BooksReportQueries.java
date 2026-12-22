package com.setupsworks.meno.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads for the cash book, the bank book and the day book (ACC-06). Plain JDBC under RLS, filtering on tenant_id as well. Dr is positive in the signed figures. */
@Repository
public class BooksReportQueries {

    public record MoneyLedger(UUID id, String name) {
    }

    public record MoneyEntry(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType, UUID sourceId, String ledgerName, String side, BigDecimal amount, String counterName, int counterCount) {
    }

    public record VoucherRow(UUID id, LocalDate date, String voucherType, String narration, String sourceType, UUID sourceId, BigDecimal total) {
    }

    private static final String UNDER = """
            with recursive under as (
                select id from ledger_group where tenant_id = :tenantId and system_code = :code
                union all
                select g.id from ledger_group g join under u on g.parent_id = u.id where g.tenant_id = :tenantId),
            money as (
                select a.id, a.name,
                       case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance else 0 end as opening
                  from ledger_account a left join system_ledger s on s.system_code = a.system_code
                 where a.tenant_id = :tenantId and a.party_id is null
                   and (a.group_id in (select id from under) or (a.group_id is null and s.group_code = :code)))
            """;

    private final NamedParameterJdbcTemplate jdbc;

    BooksReportQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource p(UUID tenantId, String group) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("code", group);
    }

    public List<MoneyLedger> ledgers(UUID tenantId, String group) {
        return jdbc.query(UNDER + "select id, name from money order by name", p(tenantId, group), (rs, n) -> new MoneyLedger(rs.getObject(1, UUID.class), rs.getString(2)));
    }

    /** Opening balances plus every entry dated before the day, of every ledger under the group. */
    public BigDecimal before(UUID tenantId, String group, LocalDate day) {
        return jdbc.queryForObject(UNDER + """
                select coalesce((select sum(opening) from money), 0)
                     + coalesce((select sum(case e.side when 'DR' then e.amount else -e.amount end)
                                   from voucher_entry e join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                                  where e.tenant_id = :tenantId and e.ledger_id in (select id from money) and v.voucher_date < :day), 0)""",
                p(tenantId, group).addValue("day", Date.valueOf(day)), BigDecimal.class);
    }

    /** Every entry on the group's ledgers in the period, oldest first, with the other ledger of the voucher when there is exactly one. */
    public List<MoneyEntry> entries(UUID tenantId, String group, LocalDate from, LocalDate to, int limit) {
        return jdbc.query(UNDER + """
                select v.voucher_date, v.id, v.voucher_type, v.narration, v.source_type, v.source_id, m.name, e.side, e.amount,
                       (select case when count(distinct o.ledger_id) = 1 then max(a2.name) end
                          from voucher_entry o join ledger_account a2 on a2.id = o.ledger_id and a2.tenant_id = o.tenant_id
                         where o.tenant_id = e.tenant_id and o.voucher_id = e.voucher_id and o.ledger_id not in (select id from money)) as counter,
                       (select count(distinct o.ledger_id) from voucher_entry o
                         where o.tenant_id = e.tenant_id and o.voucher_id = e.voucher_id and o.ledger_id not in (select id from money)) as counters
                  from voucher_entry e
                  join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                  join money m on m.id = e.ledger_id
                 where e.tenant_id = :tenantId and v.voucher_date between :from and :to
                 order by v.voucher_date, v.created_at, v.id, e.line_no limit :limit""",
                p(tenantId, group).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("limit", limit),
                (rs, n) -> new MoneyEntry(rs.getObject(1, LocalDate.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8),
                        rs.getBigDecimal(9), rs.getString(10), rs.getInt(11)));
    }

    private static String dayWhere(String type, MapSqlParameterSource p) {
        String w = " where v.tenant_id = :tenantId and v.voucher_date between :from and :to";
        if (type != null) {
            w += " and v.voucher_type = :type";
            p.addValue("type", type);
        }
        return w;
    }

    public long dayCount(UUID tenantId, LocalDate from, LocalDate to, String type) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to));
        Long n = jdbc.queryForObject("select count(*) from voucher v" + dayWhere(type, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public BigDecimal dayTotal(UUID tenantId, LocalDate from, LocalDate to, String type) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to));
        return jdbc.queryForObject("select coalesce(sum(v.total), 0) from voucher v" + dayWhere(type, p), p, BigDecimal.class);
    }

    public List<VoucherRow> day(UUID tenantId, LocalDate from, LocalDate to, String type, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)).addValue("o", offset).addValue("n", limit);
        return jdbc.query("select v.id, v.voucher_date, v.voucher_type, v.narration, v.source_type, v.source_id, v.total from voucher v" + dayWhere(type, p)
                + " order by v.voucher_date, v.created_at, v.id offset :o limit :n", p,
                (rs, n) -> new VoucherRow(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getBigDecimal(7)));
    }

    public List<String> voucherTypes(UUID tenantId) {
        return jdbc.queryForList("select distinct voucher_type from voucher where tenant_id = :tenantId order by 1", new MapSqlParameterSource("tenantId", tenantId), String.class);
    }
}
