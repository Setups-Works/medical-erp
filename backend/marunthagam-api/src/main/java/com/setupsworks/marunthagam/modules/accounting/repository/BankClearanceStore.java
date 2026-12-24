package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Bank balances, unreconciled bank entries and their cleared marks (ACX-08). Plain JDBC under RLS, filtering on tenant_id as well. Dr is positive in the signed figures. */
@Repository
public class BankClearanceStore {

    static final String BANK = "BANK_ACCOUNTS";

    /** {@code cleared} is the opening balance plus every cleared entry: what the bank statement should show. */
    public record Account(UUID ledgerId, String name, BigDecimal balance, BigDecimal cleared, long waiting, BigDecimal waitingIn, BigDecimal waitingOut, LocalDate oldestWaiting) {
    }

    public record Row(UUID entryId, UUID voucherId, LocalDate date, String voucherType, String narration, UUID ledgerId, String ledgerName, String side, BigDecimal amount, LocalDate clearedOn) {
    }

    private static final String ENTRIES = """
             from voucher_entry e
             join voucher v on v.tenant_id = e.tenant_id and v.id = e.voucher_id
             join money m on m.id = e.ledger_id
             left join bank_entry_clearance c on c.tenant_id = e.tenant_id and c.voucher_entry_id = e.id
            where e.tenant_id = :tenantId and v.voucher_date <= :today""";

    private final NamedParameterJdbcTemplate jdbc;

    BankClearanceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource p(UUID tenantId, LocalDate today) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("code", BANK).addValue("today", Date.valueOf(today));
    }

    public List<Account> accounts(UUID tenantId, LocalDate today) {
        return jdbc.query(BooksReportQueries.UNDER + ", x as (select e.ledger_id, e.side, e.amount, v.voucher_date, c.id as mark" + ENTRIES + """
                )
                select m.id, m.name,
                       m.opening + coalesce(sum(case x.side when 'DR' then x.amount else -x.amount end), 0),
                       m.opening + coalesce(sum(case x.side when 'DR' then x.amount else -x.amount end) filter (where x.mark is not null), 0),
                       count(x.ledger_id) filter (where x.mark is null),
                       coalesce(sum(x.amount) filter (where x.mark is null and x.side = 'DR'), 0),
                       coalesce(sum(x.amount) filter (where x.mark is null and x.side = 'CR'), 0),
                       min(x.voucher_date) filter (where x.mark is null)
                  from money m left join x on x.ledger_id = m.id
                 group by m.id, m.name, m.opening order by m.name, m.id""", p(tenantId, today),
                (rs, n) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getLong(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getObject(8, LocalDate.class)));
    }

    private static String where(UUID ledgerId, boolean cleared, MapSqlParameterSource p) {
        String w = cleared ? " and c.id is not null" : " and c.id is null";
        if (ledgerId != null) {
            w += " and e.ledger_id = :ledgerId";
            p.addValue("ledgerId", ledgerId);
        }
        return w;
    }

    public long count(UUID tenantId, LocalDate today, UUID ledgerId, boolean cleared) {
        MapSqlParameterSource p = p(tenantId, today);
        Long n = jdbc.queryForObject(BooksReportQueries.UNDER + "select count(*)" + ENTRIES + where(ledgerId, cleared, p), p, Long.class);
        return n == null ? 0 : n;
    }

    private static final String ROW = "select e.id, v.id, v.voucher_date, v.voucher_type, v.narration, m.id, m.name, e.side, e.amount, c.cleared_on";

    /** Unreconciled: oldest first, those need attention. Cleared: the latest first. */
    public List<Row> list(UUID tenantId, LocalDate today, UUID ledgerId, boolean cleared, int offset, int limit) {
        MapSqlParameterSource p = p(tenantId, today).addValue("o", offset).addValue("n", limit);
        String order = cleared ? " order by c.cleared_on desc, v.voucher_date desc, e.id" : " order by v.voucher_date, v.created_at, e.id";
        return jdbc.query(BooksReportQueries.UNDER + ROW + ENTRIES + where(ledgerId, cleared, p) + order + " offset :o limit :n", p, BankClearanceStore::row);
    }

    /** The named entries that are on a bank ledger of this business, locked so that two people can't mark the same one. */
    public List<Row> byIds(UUID tenantId, LocalDate today, Collection<UUID> ids) {
        return jdbc.query(BooksReportQueries.UNDER + ROW + ENTRIES + " and e.id in (:ids) order by e.id for update of e", p(tenantId, today).addValue("ids", ids), BankClearanceStore::row);
    }

    private static Row row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getString(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8),
                rs.getBigDecimal(9), rs.getObject(10, LocalDate.class));
    }

    public void mark(UUID tenantId, Collection<UUID> entryIds, LocalDate clearedOn, UUID userId, Instant now) {
        jdbc.batchUpdate("insert into bank_entry_clearance (id, tenant_id, voucher_entry_id, cleared_on, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :e, :on, :now, :u, :now, :u)",
                entryIds.stream().map(e -> new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId).addValue("e", e).addValue("on", Date.valueOf(clearedOn)).addValue("now", Timestamp.from(now)).addValue("u", userId))
                        .toArray(MapSqlParameterSource[]::new));
    }

    public void unmark(UUID tenantId, Collection<UUID> entryIds) {
        jdbc.update("delete from bank_entry_clearance where tenant_id = :tenantId and voucher_entry_id in (:ids)", new MapSqlParameterSource("tenantId", tenantId).addValue("ids", entryIds));
    }
}
