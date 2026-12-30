package com.setupsworks.marunthagam.modules.accounting.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Financial years and their closing (PLT-04). Plain JDBC under RLS; every statement names the tenant. */
@Repository
public class YearClosingStore {

    public record Year(UUID id, UUID companyId, String companyName, LocalDate start, LocalDate end, String status, long version) {
    }

    public record Closing(UUID id, UUID fyId, String status, BigDecimal income, BigDecimal expense, BigDecimal netProfit, BigDecimal stockValue, int ledgers, UUID lockId, String note, Instant closedAt, Instant reopenedAt,
            String reopenReason, long version) {
    }

    public record LedgerLine(UUID ledgerId, String name, String kind, BigDecimal balance, BigDecimal movement) {
    }

    public record StockLine(UUID branchId, UUID itemId, String itemName, BigDecimal qty, BigDecimal value) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    YearClosingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    // ------------------------------------------------------------------ years

    private static final String YEAR = "select f.id, f.company_id, coalesce(c.trade_name, c.legal_name), f.start_date, f.end_date, f.status, f.version from financial_year f join company c on c.id = f.company_id and c.tenant_id = f.tenant_id ";

    private static Year year(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Year(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getLong(7));
    }

    public List<Year> years(UUID tenantId) {
        return jdbc.query(YEAR + "where f.tenant_id = :tenantId order by c.created_at, f.start_date desc", t(tenantId), YearClosingStore::year);
    }

    public Optional<Year> year(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(YEAR + "where f.tenant_id = :tenantId and f.id = :id" + (forUpdate ? " for update of f" : ""), t(tenantId).addValue("id", id), YearClosingStore::year).stream().findFirst();
    }

    public Optional<Year> nextYear(UUID tenantId, UUID companyId, LocalDate after) {
        return jdbc.query(YEAR + "where f.tenant_id = :tenantId and f.company_id = :c and f.start_date = :s", t(tenantId).addValue("c", companyId).addValue("s", Date.valueOf(after.plusDays(1))), YearClosingStore::year).stream().findFirst();
    }

    public boolean earlierOpenYear(UUID tenantId, UUID companyId, LocalDate before) {
        Long n = jdbc.queryForObject("select count(*) from financial_year where tenant_id = :tenantId and company_id = :c and end_date < :d and status = 'OPEN'", t(tenantId).addValue("c", companyId).addValue("d", Date.valueOf(before)), Long.class);
        return n != null && n > 0;
    }

    public UUID insertYear(UUID tenantId, UUID companyId, LocalDate start, LocalDate end, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("insert into financial_year (id, tenant_id, company_id, start_date, end_date, books_start_date, created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :c, :s, :e, :s, :now, :u, :now, :u)",
                t(tenantId).addValue("id", id).addValue("c", companyId).addValue("s", Date.valueOf(start)).addValue("e", Date.valueOf(end)).addValue("now", Timestamp.from(now)).addValue("u", userId));
        return id;
    }

    public void setYearStatus(UUID tenantId, UUID id, String status, UUID userId, Instant now) {
        jdbc.update("update financial_year set status = :s, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id", t(tenantId).addValue("id", id).addValue("s", status).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    /** The number series of the earlier year (not device blocks, active) become the new year's, counting from 1 again. Returns how many. */
    public int copySeries(UUID tenantId, UUID fromFy, UUID toFy, UUID userId, Instant now) {
        return jdbc.update("""
                insert into number_series (id, tenant_id, branch_id, doc_type, fy_id, prefix, padding, next_value, is_active, created_at, created_by, updated_at, updated_by)
                select gen_random_uuid(), tenant_id, branch_id, doc_type, :to, prefix, padding, 1, true, :now, :u, :now, :u
                  from number_series s where s.tenant_id = :tenantId and s.fy_id = :from and s.device_id is null and s.is_active
                   and not exists (select 1 from number_series x where x.tenant_id = s.tenant_id and x.branch_id = s.branch_id and x.doc_type = s.doc_type and x.fy_id = :to and x.device_id is null)""",
                t(tenantId).addValue("from", fromFy).addValue("to", toFy).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    // ------------------------------------------------------------------ closing

    private static final String CLOSING = "select id, fy_id, status, income, expense, net_profit, stock_value, ledgers, lock_id, note, closed_at, reopened_at, reopen_reason, version from fy_closing ";

    private static Closing closing(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp re = rs.getTimestamp(12);
        return new Closing(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getInt(8), rs.getObject(9, UUID.class), rs.getString(10),
                rs.getTimestamp(11).toInstant(), re == null ? null : re.toInstant(), rs.getString(13), rs.getLong(14));
    }

    /** The latest closing of each year (a reopened one is kept as history; the newest row wins). */
    public List<Closing> closings(UUID tenantId) {
        return jdbc.query(CLOSING + "where tenant_id = :tenantId order by closed_at", t(tenantId), YearClosingStore::closing);
    }

    public Optional<Closing> activeClosing(UUID tenantId, UUID fyId, boolean forUpdate) {
        return jdbc.query(CLOSING + "where tenant_id = :tenantId and fy_id = :f and status = 'CLOSED'" + (forUpdate ? " for update" : ""), t(tenantId).addValue("f", fyId), YearClosingStore::closing).stream().findFirst();
    }

    public Optional<Closing> latestClosing(UUID tenantId, UUID fyId) {
        return jdbc.query(CLOSING + "where tenant_id = :tenantId and fy_id = :f order by closed_at desc limit 1", t(tenantId).addValue("f", fyId), YearClosingStore::closing).stream().findFirst();
    }

    /** Every ledger with its balance on the last day and the year's movement (Dr positive); only ledgers that have either. */
    public List<LedgerLine> ledgerLines(UUID tenantId, LocalDate start, LocalDate end) {
        return jdbc.query("""
                select a.id, a.name, a.kind,
                       coalesce(case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance end, 0)
                         + coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date <= :end), 0) as balance,
                       coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date between :start and :end), 0) as movement
                  from ledger_account a
                  left join voucher_entry e on e.ledger_id = a.id and e.tenant_id = a.tenant_id
                  left join voucher v on v.id = e.voucher_id and v.tenant_id = e.tenant_id
                 where a.tenant_id = :tenantId
                 group by a.id, a.name, a.kind, a.opening_side, a.opening_balance
                having coalesce(case a.opening_side when 'DR' then a.opening_balance when 'CR' then -a.opening_balance end, 0)
                         + coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date <= :end), 0) <> 0
                    or coalesce(sum(case e.side when 'DR' then e.amount else -e.amount end) filter (where v.voucher_date between :start and :end), 0) <> 0
                 order by a.kind, a.name""", t(tenantId).addValue("start", Date.valueOf(start)).addValue("end", Date.valueOf(end)),
                (rs, n) -> new LedgerLine(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    /** Stock on hand at the end of the day (India time) per branch of the company and item, by the business's valuation method ({@code stock_unit_cost}). */
    public List<StockLine> stockLines(UUID tenantId, UUID companyId, Instant endOfDay) {
        return jdbc.query("""
                select m.branch_id, b.item_id, i.name, sum(m.qty_change) as qty, sum(m.qty_change * coalesce(uc.unit_cost, 0)) as value
                  from inventory_movement m
                  join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id and b.branch_id = m.branch_id
                  join stock_unit_cost(:tenantId, :end) uc on uc.batch_id = m.batch_id
                  join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                  join branch br on br.id = m.branch_id and br.tenant_id = m.tenant_id
                 where m.tenant_id = :tenantId and br.company_id = :c and m.occurred_at < :end
                 group by m.branch_id, b.item_id, i.name
                having sum(m.qty_change) > 0
                 order by i.name""", t(tenantId).addValue("c", companyId).addValue("end", Timestamp.from(endOfDay)),
                (rs, n) -> new StockLine(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    public UUID insertClosing(UUID tenantId, UUID fyId, BigDecimal income, BigDecimal expense, BigDecimal net, BigDecimal stock, int ledgers, UUID lockId, String note, List<LedgerLine> lines, List<StockLine> stockLines, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into fy_closing (id, tenant_id, fy_id, income, expense, net_profit, stock_value, ledgers, lock_id, note, closed_at, closed_by, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :fy, :i, :e, :n, :s, :l, :lock, :note, :now, :u, :now, :u, :now, :u)""",
                t(tenantId).addValue("id", id).addValue("fy", fyId).addValue("i", income).addValue("e", expense).addValue("n", net).addValue("s", stock).addValue("l", ledgers).addValue("lock", lockId, java.sql.Types.OTHER).addValue("note", note)
                        .addValue("now", Timestamp.from(now)).addValue("u", userId));
        for (LedgerLine l : lines) {
            jdbc.update("insert into fy_closing_ledger (id, tenant_id, closing_id, ledger_id, ledger_name, kind, balance, year_movement) values (:id, :tenantId, :c, :l, :n, :k, :b, :m)",
                    t(tenantId).addValue("id", Uuids.v7()).addValue("c", id).addValue("l", l.ledgerId()).addValue("n", l.name()).addValue("k", l.kind()).addValue("b", l.balance()).addValue("m", l.movement()));
        }
        for (StockLine s : stockLines) {
            jdbc.update("insert into fy_closing_stock (id, tenant_id, closing_id, branch_id, item_id, item_name, qty, value) values (:id, :tenantId, :c, :b, :i, :n, :q, :v)",
                    t(tenantId).addValue("id", Uuids.v7()).addValue("c", id).addValue("b", s.branchId()).addValue("i", s.itemId()).addValue("n", s.itemName()).addValue("q", s.qty()).addValue("v", s.value()));
        }
        return id;
    }

    public void reopen(UUID tenantId, UUID closingId, String reason, UUID userId, Instant now) {
        jdbc.update("update fy_closing set status = 'REOPENED', reopened_at = :now, reopened_by = :u, reopen_reason = :r, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :tenantId and id = :id",
                t(tenantId).addValue("id", closingId).addValue("r", reason).addValue("now", Timestamp.from(now)).addValue("u", userId));
    }

    public List<LedgerLine> savedLedgers(UUID tenantId, UUID closingId) {
        return jdbc.query("select ledger_id, ledger_name, kind, balance, year_movement from fy_closing_ledger where tenant_id = :tenantId and closing_id = :c order by kind, ledger_name", t(tenantId).addValue("c", closingId),
                (rs, n) -> new LedgerLine(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    public List<StockLine> savedStock(UUID tenantId, UUID closingId, int limit) {
        return jdbc.query("select branch_id, item_id, item_name, qty, value from fy_closing_stock where tenant_id = :tenantId and closing_id = :c order by item_name limit :n", t(tenantId).addValue("c", closingId).addValue("n", limit),
                (rs, n) -> new StockLine(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
    }

    public long savedStockCount(UUID tenantId, UUID closingId) {
        Long n = jdbc.queryForObject("select count(*) from fy_closing_stock where tenant_id = :tenantId and closing_id = :c", t(tenantId).addValue("c", closingId), Long.class);
        return n == null ? 0 : n;
    }
}
