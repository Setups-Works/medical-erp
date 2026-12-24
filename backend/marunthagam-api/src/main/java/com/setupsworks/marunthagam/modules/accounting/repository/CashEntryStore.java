package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Expense and income entries (ACC-05, ACX-02): read from the vouchers themselves, under the caller's RLS tenant. */
@Repository
public class CashEntryStore {

    public record Choice(UUID id, String name) {
    }

    /** {@code accountId} is the expense or income ledger; {@code moneyId} the cash or bank ledger. */
    public record Row(UUID id, LocalDate date, UUID accountId, String account, UUID moneyId, String money,
            BigDecimal amount, String narration, boolean reversed) {
    }

    /** Cash-in-hand and Bank Accounts ledgers, whichever way they were made (group, or the reference list). */
    private static final String MONEY_LEDGERS = """
            with recursive money as (
                select id from ledger_group where tenant_id = :tenantId and system_code in ('CASH_IN_HAND', 'BANK_ACCOUNTS')
                union all
                select g.id from ledger_group g join money m on g.parent_id = m.id where g.tenant_id = :tenantId)
            select a.id, a.name from ledger_account a left join system_ledger s on s.system_code = a.system_code
             where a.tenant_id = :tenantId and a.party_id is null and a.kind = 'ASSET'
               and (a.group_id in (select id from money)
                    or (a.group_id is null and s.group_code in ('CASH_IN_HAND', 'BANK_ACCOUNTS')))
             order by lower(a.name), a.id""";

    private final NamedParameterJdbcTemplate jdbc;

    CashEntryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Choice> moneyLedgers(UUID tenantId) {
        return jdbc.query(MONEY_LEDGERS, new MapSqlParameterSource("tenantId", tenantId), choice());
    }

    public List<Choice> accounts(UUID tenantId, String nature) {
        return jdbc.query("""
                select id, name from ledger_account
                 where tenant_id = :tenantId and party_id is null and kind = :kind order by lower(name), id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", nature), choice());
    }

    private static RowMapper<Choice> choice() {
        return (rs, n) -> new Choice(rs.getObject("id", UUID.class), rs.getString("name"));
    }

    /** {@code type} is EXPENSE or INCOME; the account side is Dr for an expense and Cr for income. */
    private static final String ENTRIES = """
            select v.source_id, v.voucher_date, v.total, v.narration,
                   a.id as account_id, a.name as account, c.id as money_id, c.name as money,
                   exists (select 1 from voucher r where r.tenant_id = v.tenant_id and r.source_type = v.source_type
                              and r.source_id = v.source_id and r.voucher_type = v.voucher_type || '_REVERSAL') as reversed
              from voucher v
              join voucher_entry ea on ea.tenant_id = v.tenant_id and ea.voucher_id = v.id and ea.side = :side
              join ledger_account a on a.tenant_id = v.tenant_id and a.id = ea.ledger_id
              join voucher_entry ec on ec.tenant_id = v.tenant_id and ec.voucher_id = v.id and ec.side <> :side
              join ledger_account c on c.tenant_id = v.tenant_id and c.id = ec.ledger_id
             where v.tenant_id = :tenantId and v.source_type = :type and v.voucher_type = :type""";

    private static MapSqlParameterSource params(UUID tenantId, String type) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("type", type)
                .addValue("side", "EXPENSE".equals(type) ? "DR" : "CR");
    }

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("source_id", UUID.class),
            rs.getObject("voucher_date", LocalDate.class), rs.getObject("account_id", UUID.class),
            rs.getString("account"), rs.getObject("money_id", UUID.class), rs.getString("money"),
            rs.getBigDecimal("total"), rs.getString("narration"), rs.getBoolean("reversed"));

    public Optional<Row> find(UUID tenantId, String type, UUID sourceId) {
        return jdbc.query(ENTRIES + " and v.source_id = :sid", params(tenantId, type).addValue("sid", sourceId), ROW)
                .stream().findFirst();
    }

    /** Newest first. */
    public List<Row> list(UUID tenantId, String type, LocalDate from, LocalDate to, int limit) {
        return jdbc.query(ENTRIES + " and v.voucher_date between :from and :to order by v.voucher_date desc, v.id desc limit :limit",
                params(tenantId, type).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to))
                        .addValue("limit", limit), ROW);
    }

    /** What the entries not reversed add up to over the whole period, not only the rows listed. */
    public BigDecimal total(UUID tenantId, String type, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("""
                select coalesce(sum(v.total), 0) from voucher v
                 where v.tenant_id = :tenantId and v.source_type = :type and v.voucher_type = :type
                   and v.voucher_date between :from and :to
                   and not exists (select 1 from voucher r where r.tenant_id = v.tenant_id and r.source_type = v.source_type
                                      and r.source_id = v.source_id and r.voucher_type = v.voucher_type || '_REVERSAL')""",
                params(tenantId, type).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                BigDecimal.class);
    }

    /** Those of {@code ids} that have no voucher of this source yet, in the same order. */
    public List<UUID> unposted(UUID tenantId, List<UUID> ids, String sourceType) {
        var have = new java.util.HashSet<>(jdbc.queryForList(
                "select source_id from voucher where tenant_id = :tenantId and source_type = :st",
                new MapSqlParameterSource("tenantId", tenantId).addValue("st", sourceType), UUID.class));
        return ids.stream().filter(id -> !have.contains(id)).toList();
    }

    /** Opening balances plus vouchers up to the date of every ledger under a group, Dr positive. */
    public BigDecimal balance(UUID tenantId, String groupCode, LocalDate asOn) {
        return jdbc.queryForObject("""
                with recursive under as (
                    select id from ledger_group where tenant_id = :tenantId and system_code = :code
                    union all
                    select g.id from ledger_group g join under u on g.parent_id = u.id where g.tenant_id = :tenantId),
                ledgers as (
                    select a.id, case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance
                                  else 0 end as opening
                      from ledger_account a left join system_ledger s on s.system_code = a.system_code
                     where a.tenant_id = :tenantId and a.party_id is null
                       and (a.group_id in (select id from under) or (a.group_id is null and s.group_code = :code)))
                select coalesce((select sum(opening) from ledgers), 0)
                     + coalesce((select sum(case e.side when 'DR' then e.amount else -e.amount end)
                                   from voucher_entry e join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                                  where e.tenant_id = :tenantId and e.ledger_id in (select id from ledgers)
                                    and v.voucher_date <= :asOn), 0)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", groupCode)
                        .addValue("asOn", Date.valueOf(asOn)), BigDecimal.class);
    }
}
