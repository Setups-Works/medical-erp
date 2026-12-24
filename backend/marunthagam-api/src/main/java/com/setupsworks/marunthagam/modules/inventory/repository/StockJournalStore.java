package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The stock journal's two tables. Stock itself moves through {@link StockVoucherStore}'s ledger writer. */
@Repository
public class StockJournalStore {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String notes, String status,
            Instant reversedAt, String reverseReason, long version) {
    }

    public record Line(UUID id, String side, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry,
            BigDecimal mrp, BigDecimal unitCost, BigDecimal qty) {
    }

    private static final String HEADER = """
            select j.id, j.branch_id, b.name as branch_name, j.doc_no, j.doc_date, j.notes, j.status, j.reversed_at, j.reverse_reason, j.version
              from stock_journal j join branch b on b.id = j.branch_id where j.tenant_id = :t""";

    private final NamedParameterJdbcTemplate jdbc;

    StockJournalStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertHeader(UUID tenantId, UUID id, UUID branchId, UUID fyId, String docNo, LocalDate date, String notes, UUID key,
            UUID by, Instant at) {
        jdbc.update("""
                insert into stock_journal (id, tenant_id, branch_id, fy_id, doc_no, doc_date, notes, idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :fy, :no, :date, :notes, :key, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("branch", branchId).addValue("fy", fyId)
                        .addValue("no", docNo).addValue("date", Date.valueOf(date)).addValue("notes", notes).addValue("key", key, Types.OTHER)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
    }

    public UUID insertLine(UUID tenantId, UUID journalId, String side, int lineNo, UUID itemId, UUID batchId, String batchNo, LocalDate expiry,
            BigDecimal mrp, BigDecimal unitCost, BigDecimal qty, UUID by, Instant at) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into stock_journal_line (id, tenant_id, journal_id, side, line_no, item_id, batch_id, batch_no, expiry_date, mrp, unit_cost, qty, created_at, created_by)
                values (:id, :t, :j, :side, :no, :item, :batch, :bno, :exp, :mrp, :cost, :qty, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("j", journalId).addValue("side", side).addValue("no", lineNo)
                        .addValue("item", itemId).addValue("batch", batchId).addValue("bno", batchNo).addValue("exp", Date.valueOf(expiry))
                        .addValue("mrp", mrp).addValue("cost", unitCost).addValue("qty", qty).addValue("by", by, Types.OTHER)
                        .addValue("at", Timestamp.from(at)));
        return id;
    }

    /** What one pack of the batch cost: landed cost, else purchase rate, else nothing. */
    public BigDecimal unitCost(UUID tenantId, UUID batchId) {
        return jdbc.queryForObject("select coalesce(landed_cost, purchase_rate, 0) from batch where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", batchId), BigDecimal.class);
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " and j.id = :id" + (forUpdate ? " for update of j" : ""),
                new MapSqlParameterSource("t", tenantId).addValue("id", id), StockJournalStore::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(HEADER + " and j.idempotency_key = :key", new MapSqlParameterSource("t", tenantId).addValue("key", key),
                StockJournalStore::header).stream().findFirst();
    }

    public long count(UUID tenantId, String like) {
        Long n = jdbc.queryForObject("select count(*) from stock_journal j where j.tenant_id = :t" + where(like), 
                new MapSqlParameterSource("t", tenantId).addValue("like", like), Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, String like, long offset, int size) {
        return jdbc.query(HEADER + where(like) + " order by j.doc_date desc, j.created_at desc, j.id desc offset :offset limit :size",
                new MapSqlParameterSource("t", tenantId).addValue("like", like).addValue("offset", offset).addValue("size", size),
                StockJournalStore::header);
    }

    public List<Line> lines(UUID tenantId, UUID journalId) {
        return jdbc.query("""
                select l.id, l.side, l.line_no, l.item_id, i.name as item_name, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.unit_cost, l.qty
                  from stock_journal_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.journal_id = :j order by l.side desc, l.line_no""",
                new MapSqlParameterSource("t", tenantId).addValue("j", journalId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getString("side"), rs.getInt("line_no"),
                        rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getObject("batch_id", UUID.class),
                        rs.getString("batch_no"), rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("unit_cost"), rs.getBigDecimal("qty")));
    }

    public boolean reverse(UUID tenantId, UUID id, long version, String reason, UUID by, Instant at) {
        return jdbc.update("""
                update stock_journal set status = 'REVERSED', reversed_at = :at, reversed_by = :by, reverse_reason = :reason, updated_at = :at,
                       updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'POSTED'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("reason", reason)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    private static String where(String like) {
        return like == null ? "" : " and lower(j.doc_no) like :like escape '\\'";
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        Timestamp reversed = rs.getTimestamp("reversed_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(), rs.getString("notes"), rs.getString("status"),
                reversed == null ? null : reversed.toInstant(), rs.getString("reverse_reason"), rs.getLong("version"));
    }
}
