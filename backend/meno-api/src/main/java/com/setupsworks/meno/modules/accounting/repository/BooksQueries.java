package com.setupsworks.meno.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reads of the books: ledgers with their balances, one ledger's entries, the trial balance. Amounts are signed with
 * Dr positive and Cr negative inside the queries; the service turns that into a Dr or Cr figure. Plain JDBC under the
 * caller's RLS tenant, filtering on tenant_id as well.
 */
@Repository
public class BooksQueries {

    /** {@code balance}: opening plus the vouchers up to the date, Dr positive. */
    public record LedgerRow(UUID id, String code, String name, String kind, String systemCode, UUID partyId,
            BigDecimal opening, BigDecimal debit, BigDecimal credit) {

        public BigDecimal balance() {
            return opening.add(debit).subtract(credit);
        }
    }

    public record EntryRow(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType,
            UUID sourceId, String side, BigDecimal amount) {
    }

    public record VoucherRow(UUID id, LocalDate date, String voucherType, String narration, String sourceType, UUID sourceId, UUID branchId, BigDecimal total) {
    }

    public record VoucherLineRow(int lineNo, UUID ledgerId, String ledgerCode, String ledgerName, String side, BigDecimal amount) {
    }

    public record MoneyLedgerRow(UUID id, String code, String name) {
    }

    public record MoneyEntryRow(LocalDate date, UUID voucherId, String voucherType, String narration, String sourceType,
            UUID sourceId, UUID ledgerId, String ledgerName, String particulars, String side, BigDecimal amount) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    BooksQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String LEDGERS = """
            select a.id, a.code, a.name, a.kind, a.system_code, a.party_id,
                   case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance else 0 end as opening,
                   coalesce((select sum(e.amount) from voucher_entry e join voucher v
                                on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                              where e.tenant_id = a.tenant_id and e.ledger_id = a.id and e.side = 'DR'
                                and v.voucher_date <= :asOn), 0) as debit,
                   coalesce((select sum(e.amount) from voucher_entry e join voucher v
                                on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                              where e.tenant_id = a.tenant_id and e.ledger_id = a.id and e.side = 'CR'
                                and v.voucher_date <= :asOn), 0) as credit
              from ledger_account a
             where a.tenant_id = :tenantId
               and (cast(:kind as text) is null or a.kind = :kind)
               and (cast(:q as text) is null or lower(a.name) like :q or lower(a.code) like :q)
             order by a.kind, lower(a.name), a.id
             limit 1000""";

    public List<LedgerRow> ledgers(UUID tenantId, LocalDate asOn, String kind, String q) {
        return jdbc.query(LEDGERS, new MapSqlParameterSource("tenantId", tenantId).addValue("asOn", Date.valueOf(asOn))
                .addValue("kind", kind, Types.VARCHAR)
                .addValue("q", q == null ? null : "%" + q.toLowerCase().replace("%", "") + "%", Types.VARCHAR),
                (rs, n) -> new LedgerRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getString("kind"), rs.getString("system_code"), rs.getObject("party_id", UUID.class),
                        rs.getBigDecimal("opening"), rs.getBigDecimal("debit"), rs.getBigDecimal("credit")));
    }

    public Optional<LedgerRow> ledger(UUID tenantId, UUID id, LocalDate asOn) {
        return ledgers(tenantId, asOn, null, null).stream().filter(l -> l.id().equals(id)).findFirst();
    }

    /** One ledger's entries between two dates, oldest first (date, then voucher id, then line). */
    public List<EntryRow> entries(UUID tenantId, UUID ledgerId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select v.voucher_date, v.id, v.voucher_type, v.narration, v.source_type, v.source_id, e.side, e.amount
                  from voucher_entry e join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                 where e.tenant_id = :tenantId and e.ledger_id = :ledger and v.voucher_date between :from and :to
                 order by v.voucher_date, v.id, e.line_no limit 2000""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ledger", ledgerId)
                        .addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                (rs, n) -> new EntryRow(rs.getObject("voucher_date", LocalDate.class), rs.getObject("id", UUID.class),
                        rs.getString("voucher_type"), rs.getString("narration"), rs.getString("source_type"),
                        rs.getObject("source_id", UUID.class), rs.getString("side"), rs.getBigDecimal("amount")));
    }

    public Optional<VoucherRow> voucher(UUID tenantId, UUID id) {
        return jdbc.query("select id, voucher_date, voucher_type, narration, source_type, source_id, branch_id, total from voucher where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new VoucherRow(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getBigDecimal(8)))
                .stream().findFirst();
    }

    public List<VoucherLineRow> voucherLines(UUID tenantId, UUID voucherId) {
        return jdbc.query("""
                select e.line_no, e.ledger_id, a.code, a.name, e.side, e.amount
                  from voucher_entry e join ledger_account a on a.id = e.ledger_id and a.tenant_id = e.tenant_id
                 where e.tenant_id = :tenantId and e.voucher_id = :id order by e.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", voucherId),
                (rs, n) -> new VoucherLineRow(rs.getInt(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getBigDecimal(6)));
    }

    /** The balance of a ledger before a date: opening plus every entry dated earlier. */
    public BigDecimal balanceBefore(UUID tenantId, UUID ledgerId, LocalDate before) {
        return jdbc.queryForObject("""
                select coalesce(case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance end, 0)
                     + coalesce((select sum(case e.side when 'DR' then e.amount else -e.amount end)
                                   from voucher_entry e join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                                  where e.tenant_id = a.tenant_id and e.ledger_id = a.id and v.voucher_date < :before), 0)
                  from ledger_account a where a.tenant_id = :tenantId and a.id = :ledger""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ledger", ledgerId)
                        .addValue("before", Date.valueOf(before)), BigDecimal.class);
    }

    /**
     * The ledgers of one book: those under the system group (and its sub-groups) given by {@code groupCode}
     * (CASH_IN_HAND for the cash book, BANK_ACCOUNTS for the bank book), by name.
     */
    public List<MoneyLedgerRow> moneyLedgers(UUID tenantId, String groupCode) {
        return jdbc.query("""
                with recursive g as (
                    select id from ledger_group where tenant_id = :tenantId and system_code = :groupCode
                    union
                    select c.id from ledger_group c join g on c.parent_id = g.id where c.tenant_id = :tenantId)
                select a.id, a.code, a.name from ledger_account a
                 where a.tenant_id = :tenantId and a.group_id in (select id from g)
                 order by lower(a.name), a.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("groupCode", groupCode),
                (rs, n) -> new MoneyLedgerRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
    }

    /** Every entry on the given ledgers between two dates, oldest first, with the other ledgers of its voucher as particulars. */
    public List<MoneyEntryRow> moneyEntries(UUID tenantId, List<UUID> ledgerIds, LocalDate from, LocalDate to) {
        return jdbc.query("""
                select v.voucher_date, v.id, v.voucher_type, v.narration, v.source_type, v.source_id, a.id as ledger_id,
                       a.name as ledger_name, e.side, e.amount,
                       (select string_agg(distinct a2.name, ', ') from voucher_entry e2
                          join ledger_account a2 on a2.tenant_id = e2.tenant_id and a2.id = e2.ledger_id
                         where e2.tenant_id = v.tenant_id and e2.voucher_id = v.id and e2.ledger_id <> e.ledger_id) as particulars
                  from voucher_entry e
                  join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
                  join ledger_account a on a.tenant_id = e.tenant_id and a.id = e.ledger_id
                 where e.tenant_id = :tenantId and e.ledger_id in (:ids) and v.voucher_date between :from and :to
                 order by v.voucher_date, v.id, e.line_no limit 2000""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", ledgerIds)
                        .addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                (rs, n) -> new MoneyEntryRow(rs.getObject("voucher_date", LocalDate.class), rs.getObject("id", UUID.class),
                        rs.getString("voucher_type"), rs.getString("narration"), rs.getString("source_type"),
                        rs.getObject("source_id", UUID.class), rs.getObject("ledger_id", UUID.class),
                        rs.getString("ledger_name"), rs.getString("particulars"), rs.getString("side"), rs.getBigDecimal("amount")));
    }

    public boolean codeTaken(UUID tenantId, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from ledger_account where tenant_id = :tenantId and lower(code) = lower(:c))",
                new MapSqlParameterSource("tenantId", tenantId).addValue("c", code), Boolean.class));
    }

    public boolean nameTaken(UUID tenantId, String name) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from ledger_account where tenant_id = :tenantId
                   and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:n))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("n", name), Boolean.class));
    }

    public long ledgerCount(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from ledger_account where tenant_id = :tenantId",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    public List<String> kinds() {
        return jdbc.queryForList("select code from lookup_option where list_code = 'ledger_kind' and active order by sort_order",
                new MapSqlParameterSource(), String.class);
    }

    public Optional<String> groupNature(UUID tenantId, UUID groupId) {
        return jdbc.queryForList("select nature from ledger_group where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", groupId), String.class).stream().findFirst();
    }

    public void insertLedger(UUID tenantId, UUID id, String code, String name, String kind, UUID groupId, UUID userId,
            Instant now) {
        jdbc.update("""
                insert into ledger_account (id, tenant_id, code, name, kind, group_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :kind, :group, :now, :by, :now, :by)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", code)
                        .addValue("name", name).addValue("kind", kind).addValue("group", groupId, Types.OTHER)
                        .addValue("now", Timestamp.from(now))
                        .addValue("by", userId, Types.OTHER));
    }
}
