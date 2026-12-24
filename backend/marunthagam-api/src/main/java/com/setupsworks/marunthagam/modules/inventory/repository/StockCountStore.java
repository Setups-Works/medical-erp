package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Stock counts (INV-09). Every statement names the tenant; stock changes only as COUNT ledger rows. */
@Repository
public class StockCountStore {

    public record Header(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, String scope, String status, String notes, Instant postedAt,
            String cancelReason, UUID idempotencyKey, long version, long lines, long counted, long differences) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, BigDecimal unitCost, BigDecimal systemQty,
            BigDecimal countedQty, BigDecimal varianceQty) {
    }

    /** A batch of the branch with what the system holds now. */
    public record Snapshot(UUID batchId, UUID itemId, String batchNo, LocalDate expiry, BigDecimal unitCost, BigDecimal qty) {
    }

    public record Filter(String status, UUID branchId) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    StockCountStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Snapshot> snapshot(UUID tenantId, UUID branchId, Collection<UUID> itemIds, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branch", branchId).addValue("limit", limit);
        String items = "";
        if (itemIds != null) {
            items = " and b.item_id in (:items)";
            p.addValue("items", itemIds);
        }
        return jdbc.query("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.landed_cost, s.qty
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                  join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.branch_id = :branch and s.qty > 0""" + items + """

                 order by i.name, b.expiry_date, b.batch_no limit :limit""", p,
                (rs, n) -> new Snapshot(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(),
                        rs.getBigDecimal(5) == null ? BigDecimal.ZERO : rs.getBigDecimal(5), rs.getBigDecimal(6)));
    }

    public void insertHeader(UUID tenantId, UUID id, UUID branchId, UUID fyId, String docNo, LocalDate date, String scope, String notes, UUID key, UUID by, Instant at) {
        jdbc.update("""
                insert into stock_count (id, tenant_id, branch_id, fy_id, doc_no, doc_date, scope, notes, idempotency_key, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :branch, :fy, :no, :date, :scope, :notes, :key, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("branch", branchId).addValue("fy", fyId).addValue("no", docNo)
                        .addValue("date", Date.valueOf(date)).addValue("scope", scope).addValue("notes", notes).addValue("key", key, Types.OTHER)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
    }

    public void insertLine(UUID tenantId, UUID countId, int no, Snapshot s, UUID by, Instant at) {
        jdbc.update("""
                insert into stock_count_line (id, tenant_id, count_id, line_no, item_id, batch_id, batch_no, expiry_date, unit_cost, system_qty, created_at, created_by, updated_at, updated_by)
                values (:id, :t, :c, :no, :item, :batch, :bno, :exp, :cost, :qty, :at, :by, :at, :by)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("c", countId).addValue("no", no).addValue("item", s.itemId())
                        .addValue("batch", s.batchId()).addValue("bno", s.batchNo()).addValue("exp", Date.valueOf(s.expiry())).addValue("cost", s.unitCost())
                        .addValue("qty", s.qty()).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
    }

    private static final String HEADER = """
            select c.id, c.branch_id, b.name as branch_name, c.doc_no, c.doc_date, c.scope, c.status, c.notes, c.posted_at, c.cancel_reason, c.idempotency_key, c.version,
                   (select count(*) from stock_count_line l where l.count_id = c.id) as lines,
                   (select count(*) from stock_count_line l where l.count_id = c.id and l.counted_qty is not null) as counted,
                   (select count(*) from stock_count_line l where l.count_id = c.id and l.counted_qty is not null and l.counted_qty <> l.system_qty) as differences
              from stock_count c join branch b on b.id = c.branch_id where c.tenant_id = :t""";

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(HEADER + " and c.id = :id" + (forUpdate ? " for update of c" : ""), new MapSqlParameterSource("t", tenantId).addValue("id", id), StockCountStore::header).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(HEADER + " and c.idempotency_key = :key", new MapSqlParameterSource("t", tenantId).addValue("key", key), StockCountStore::header).stream().findFirst();
    }

    private static String where(Filter f, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (f.status() != null) {
            w.append(" and c.status = :status");
            p.addValue("status", f.status());
        }
        if (f.branchId() != null) {
            w.append(" and c.branch_id = :branch");
            p.addValue("branch", f.branchId());
        }
        return w.toString();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId);
        Long n = jdbc.queryForObject("select count(*) from stock_count c where c.tenant_id = :t" + where(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int size) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("offset", offset).addValue("size", size);
        return jdbc.query(HEADER + where(f, p) + " order by c.doc_date desc, c.created_at desc, c.id desc offset :offset limit :size", p, StockCountStore::header);
    }

    public List<Line> lines(UUID tenantId, UUID countId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, i.name, l.batch_id, l.batch_no, l.expiry_date, l.unit_cost, l.system_qty, l.counted_qty, l.variance_qty
                  from stock_count_line l join item i on i.id = l.item_id where l.tenant_id = :t and l.count_id = :c order by l.line_no""",
                new MapSqlParameterSource("t", tenantId).addValue("c", countId),
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                        rs.getDate(7).toLocalDate(), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11)));
    }

    /** Sets what was counted (null clears it); false when the line isn't this count's. */
    public boolean setCounted(UUID tenantId, UUID countId, UUID lineId, BigDecimal qty, UUID by, Instant at) {
        return jdbc.update("""
                update stock_count_line set counted_qty = :qty, updated_at = :at, updated_by = :by
                 where tenant_id = :t and count_id = :c and id = :id""",
                new MapSqlParameterSource("t", tenantId).addValue("c", countId).addValue("id", lineId).addValue("qty", qty, Types.NUMERIC)
                        .addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    public void touch(UUID tenantId, UUID id, UUID by, Instant at) {
        jdbc.update("update stock_count set updated_at = :at, updated_by = :by, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)));
    }

    /** Locks the batch's balance (like every writer of it) and returns what it holds now; empty when there is no balance row. */
    public Optional<BigDecimal> lockBalance(UUID tenantId, UUID batchId) {
        return jdbc.query("select qty from stock_balance where tenant_id = :t and batch_id = :b for update", new MapSqlParameterSource("t", tenantId).addValue("b", batchId),
                (rs, n) -> rs.getBigDecimal(1)).stream().findFirst();
    }

    /** Applies a difference to the balance and writes the COUNT ledger row. */
    public void applyVariance(UUID tenantId, UUID branchId, UUID batchId, BigDecimal delta, UUID countId, UUID lineId, UUID by, Instant at) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branch", branchId).addValue("batch", batchId).addValue("delta", delta)
                .addValue("src", countId).addValue("line", lineId).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at)).addValue("mv", Uuids.v7());
        jdbc.update("""
                update stock_balance set qty = qty + :delta, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and batch_id = :batch""", p);
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type, source_type, source_id, source_line_id, occurred_at, created_at, created_by)
                values (:mv, :t, :branch, :batch, :delta, 'COUNT', 'STOCK_COUNT', :src, :line, :at, :at, :by)""", p);
    }

    public void setVariance(UUID tenantId, UUID lineId, BigDecimal variance) {
        jdbc.update("update stock_count_line set variance_qty = :v where tenant_id = :t and id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", lineId).addValue("v", variance));
    }

    public boolean post(UUID tenantId, UUID id, long version, UUID by, Instant at) {
        return jdbc.update("""
                update stock_count set status = 'POSTED', posted_at = :at, posted_by = :by, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'COUNTING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("by", by, Types.OTHER).addValue("at", Timestamp.from(at))) == 1;
    }

    public boolean cancel(UUID tenantId, UUID id, long version, String reason, UUID by, Instant at) {
        return jdbc.update("""
                update stock_count set status = 'CANCELLED', cancelled_at = :at, cancelled_by = :by, cancel_reason = :reason, updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :t and id = :id and version = :v and status = 'COUNTING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("v", version).addValue("reason", reason).addValue("by", by, Types.OTHER)
                        .addValue("at", Timestamp.from(at))) == 1;
    }

    private static Header header(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Timestamp posted = rs.getTimestamp("posted_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getString("scope"), rs.getString("status"), rs.getString("notes"), posted == null ? null : posted.toInstant(), rs.getString("cancel_reason"),
                rs.getObject("idempotency_key", UUID.class), rs.getLong("version"), rs.getLong("lines"), rs.getLong("counted"), rs.getLong("differences"));
    }
}
