package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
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

/** Stock inward / outward vouchers (IJX-01). Every statement names the tenant; stock moves only as ledger rows. */
@Repository
public class StockVoucherStore {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String direction, String reasonCode,
            String partyName, String reference, String notes, String status, Instant createdAt, Instant reversedAt, String reverseReason,
            UUID idempotencyKey, long version, long lineCount) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, BigDecimal mrp,
            BigDecimal unitCost, BigDecimal qty) {
    }

    public record NewHeader(UUID tenantId, UUID id, UUID branchId, UUID fyId, String docNo, LocalDate docDate, String direction, String reason,
            String partyName, String reference, String notes, UUID key, UUID by, Instant at) {
    }

    /** A batch of the branch locked for an outward line. */
    public record BatchRow(UUID id, UUID itemId, String batchNo, LocalDate expiry, BigDecimal mrp, String status, BigDecimal qty) {
    }

    public record Filter(String direction, String status, UUID branchId, String like) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StockVoucherStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insertHeader(NewHeader h) {
        jdbc.update("""
                insert into stock_voucher (id, tenant_id, branch_id, fy_id, doc_no, doc_date, direction, reason_code, party_name, reference, notes,
                    idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :fy, :no, :date, :dir, :reason, :party, :ref, :notes, :key, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", h.id()).addValue("t", h.tenantId()).addValue("branch", h.branchId()).addValue("fy", h.fyId())
                        .addValue("no", h.docNo()).addValue("date", Date.valueOf(h.docDate())).addValue("dir", h.direction()).addValue("reason", h.reason())
                        .addValue("party", h.partyName()).addValue("ref", h.reference()).addValue("notes", h.notes()).addValue("key", h.key(), Types.OTHER)
                        .addValue("by", h.by(), Types.OTHER).addValue("at", Timestamp.from(h.at())));
    }

    public UUID insertLine(UUID tenantId, UUID voucherId, int lineNo, UUID itemId, UUID batchId, String batchNo, LocalDate expiry, BigDecimal mrp,
            BigDecimal cost, BigDecimal qty, UUID by, Instant at) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into stock_voucher_line (id, tenant_id, voucher_id, line_no, item_id, batch_id, batch_no, expiry_date, mrp, unit_cost, qty, created_at, created_by)
                values (:id, :t, :v, :no, :item, :batch, :bno, :exp, :mrp, :cost, :qty, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("v", voucherId).addValue("no", lineNo).addValue("item", itemId)
                        .addValue("batch", batchId).addValue("bno", batchNo).addValue("exp", Date.valueOf(expiry)).addValue("mrp", mrp).addValue("cost", cost)
                        .addValue("qty", qty).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
        return id;
    }

    /** The batch of this branch, locked (the balance row, like every writer of the batch). */
    public Optional<BatchRow> lockBatch(UUID tenantId, UUID branchId, UUID batchId) {
        return jdbc.query("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.status, coalesce(s.qty, 0) as qty
                  from batch b left join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id = :branch and b.id = :id for update of b""",
                new MapSqlParameterSource("t", tenantId).addValue("branch", branchId).addValue("id", batchId),
                (rs, n) -> new BatchRow(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"), rs.getString("status"), rs.getBigDecimal("qty"))).stream().findFirst();
    }

    /** Receives into the batch of that identity at the branch (created when new; an existing one keeps its prices). */
    public UUID receiveBatch(UUID tenantId, UUID branchId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal mrp, BigDecimal cost, UUID by, Instant at) {
        return jdbc.queryForObject("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate, landed_cost, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :item, :bno, :exp, :mrp, :cost, :cost, :at, :by, :at, :by)
                on conflict (tenant_id, branch_id, item_id, batch_no, expiry_date, mrp) do update
                   set updated_at = excluded.updated_at, updated_by = excluded.updated_by, version = batch.version + 1
                returning id""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("branch", branchId).addValue("item", itemId)
                        .addValue("bno", batchNo).addValue("exp", Date.valueOf(expiry)).addValue("mrp", mrp).addValue("cost", cost)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)), UUID.class);
    }

    /** Adds to the balance and writes the ledger row. */
    public void credit(UUID tenantId, UUID branchId, UUID batchId, BigDecimal qty, String type, UUID voucherId, UUID lineId, UUID by, Instant at) {
        credit("STOCK_VOUCHER", tenantId, branchId, batchId, qty, type, voucherId, lineId, by, at);
    }

    /** The same for another stock document of this module; {@code source} names it on the ledger row. */
    public void credit(String source, UUID tenantId, UUID branchId, UUID batchId, BigDecimal qty, String type, UUID voucherId, UUID lineId, UUID by, Instant at) {
        MapSqlParameterSource p = movement(tenantId, branchId, batchId, qty, type, voucherId, lineId, by, at).addValue("source", source);
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at, updated_by)
                values (:batch, :t, :branch, :qty, :at, :by, :at, :by)
                on conflict (batch_id) do update set qty = stock_balance.qty + excluded.qty, updated_at = excluded.updated_at,
                       updated_by = excluded.updated_by, version = stock_balance.version + 1""", p);
        ledger(p);
    }

    /** Takes from the balance (false when it no longer holds that much) and writes the ledger row. */
    public boolean debit(UUID tenantId, UUID branchId, UUID batchId, BigDecimal qty, String type, UUID voucherId, UUID lineId, UUID by, Instant at) {
        return debit("STOCK_VOUCHER", tenantId, branchId, batchId, qty, type, voucherId, lineId, by, at);
    }

    public boolean debit(String source, UUID tenantId, UUID branchId, UUID batchId, BigDecimal qty, String type, UUID voucherId, UUID lineId, UUID by, Instant at) {
        MapSqlParameterSource p = movement(tenantId, branchId, batchId, qty.negate(), type, voucherId, lineId, by, at).addValue("source", source);
        p.addValue("take", qty);
        if (jdbc.update("""
                update stock_balance set qty = qty - :take, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and branch_id = :branch and batch_id = :batch and qty >= :take""", p) != 1) {
            return false;
        }
        ledger(p);
        return true;
    }

    private static MapSqlParameterSource movement(UUID t, UUID branch, UUID batch, BigDecimal change, String type, UUID voucher, UUID line, UUID by, Instant at) {
        return new MapSqlParameterSource("t", t).addValue("branch", branch).addValue("batch", batch).addValue("qty", change).addValue("type", type)
                .addValue("src", voucher).addValue("line", line).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)).addValue("mv", Uuids.v7());
    }

    private void ledger(MapSqlParameterSource p) {
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, source_type, source_id, source_line_id,
                       occurred_at, created_at, created_by)
                values (:mv, :t, :branch, :batch, :qty, :type, :source, :src, :line, :at, :at, :by)""", p);
    }

    private static final String HEADER = """
            select v.id, v.branch_id, b.name as branch_name, v.doc_no, v.doc_date, v.direction, v.reason_code, v.party_name, v.reference, v.notes, v.status,
                   v.created_at, v.reversed_at, v.reverse_reason, v.idempotency_key, v.version,
                   (select count(*) from stock_voucher_line l where l.voucher_id = v.id) as lines
              from stock_voucher v join branch b on b.id = v.branch_id where v.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " and v.id = :id" + (forUpdate ? " for update of v" : ""), new MapSqlParameterSource("t", tenantId).addValue("id", id),
                StockVoucherStore::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(HEADER + " and v.idempotency_key = :key", new MapSqlParameterSource("t", tenantId).addValue("key", key), StockVoucherStore::header).stream().findFirst();
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (f.direction() != null) {
            w.append(" and v.direction = :dir");
            p.addValue("dir", f.direction());
        }
        if (f.status() != null) {
            w.append(" and v.status = :status");
            p.addValue("status", f.status());
        }
        if (f.branchId() != null) {
            w.append(" and v.branch_id = :branch");
            p.addValue("branch", f.branchId());
        }
        if (f.like() != null) {
            w.append(" and (lower(v.doc_no) like :like escape '\\' or lower(coalesce(v.party_name, '')) like :like escape '\\' or lower(coalesce(v.reference, '')) like :like escape '\\')");
            p.addValue("like", f.like());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from stock_voucher v where v.tenant_id = :t" + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query(HEADER + where(f, p) + " order by v.doc_date desc, v.created_at desc, v.id desc offset :offset limit :size", p, StockVoucherStore::header);
    }

    public List<Line> lines(UUID tenantId, UUID voucherId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, i.name as item_name, l.batch_id, l.batch_no, l.expiry_date, l.mrp, l.unit_cost, l.qty
                  from stock_voucher_line l join item i on i.id = l.item_id
                 where l.tenant_id = :t and l.voucher_id = :v order by l.line_no""", new MapSqlParameterSource("t", tenantId).addValue("v", voucherId),
                (rs, n) -> new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("batch_id", UUID.class), rs.getString("batch_no"), rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("mrp"),
                        rs.getBigDecimal("unit_cost"), rs.getBigDecimal("qty")));
    }

    public boolean reverse(UUID tenantId, UUID id, long version, String reason, UUID by, Instant at) {
        return jdbc.update("""
                update stock_voucher set status = 'REVERSED', reversed_at = :at, reversed_by = :by, reverse_reason = :reason, updated_at = :at, updated_by = :by,
                       version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'POSTED'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("reason", reason).addValue("by", by, Types.OTHER)
                        .addValue("at", Timestamp.from(at))) == 1;
    }

    private static Header header(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp rev = rs.getTimestamp("reversed_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("doc_no"),
                rs.getDate("doc_date").toLocalDate(), rs.getString("direction"), rs.getString("reason_code"), rs.getString("party_name"), rs.getString("reference"),
                rs.getString("notes"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(), rev == null ? null : rev.toInstant(),
                rs.getString("reverse_reason"), rs.getObject("idempotency_key", UUID.class), rs.getLong("version"), rs.getLong("lines"));
    }
}
