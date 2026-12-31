package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Location-level stock (MKT-06): plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well.
 * A location's stock is the sum of its ledger rows ({@code inventory_movement.warehouse_id}; null = not assigned to a
 * warehouse). A move writes two ledger rows that cancel out, so {@code stock_balance} is never touched here. Every value
 * is a bound parameter; only fixed clause text is joined.
 */
@Repository
public class LocationStockStore {

    /** What narrows the list; branch, warehouse and search may be null. {@code unassigned} = only stock with no warehouse. */
    public record Filter(UUID tenantId, UUID branchId, UUID warehouseId, boolean unassigned, String search) {
    }

    public record Row(UUID batchId, String batchNo, LocalDate expiryDate, UUID itemId, String itemCode,
            String itemName, UUID branchId, String branchName, UUID warehouseId, String warehouseCode,
            String warehouseName, boolean coldRoom, BigDecimal qty) {
    }

    /** One location's total over the filter (without the warehouse part), {@code warehouseId} null = not assigned. */
    public record LocationTotal(UUID warehouseId, String warehouseCode, String warehouseName, BigDecimal qty,
            long batches) {
    }

    public record BatchInfo(UUID id, UUID branchId, String batchNo) {
    }

    public record WarehouseInfo(UUID id, UUID branchId, String name, boolean active) {
    }

    public record Move(UUID id, UUID branchId, UUID batchId, UUID fromWarehouseId, UUID toWarehouseId, BigDecimal qty,
            String note, String requestHash, Instant createdAt, long version) {
    }

    private static final String FROM = """
              from inventory_movement mv
              join batch b on b.tenant_id = mv.tenant_id and b.id = mv.batch_id
              join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
              join branch br on br.tenant_id = mv.tenant_id and br.id = mv.branch_id
              left join warehouse w on w.tenant_id = mv.tenant_id and w.id = mv.warehouse_id
             where mv.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    LocationStockStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> page(Filter f, int offset, int limit) {
        MapSqlParameterSource p = params(f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select mv.batch_id, b.batch_no, b.expiry_date, b.item_id, m.code as item_code, m.name as item_name,
                       mv.branch_id, br.name as branch_name, mv.warehouse_id, w.code as warehouse_code,
                       w.name as warehouse_name, coalesce(w.cold_room, false) as cold_room,
                       sum(mv.qty_change) as qty """
                + FROM + where(f) + """

                 group by mv.batch_id, b.batch_no, b.expiry_date, b.item_id, m.code, m.name, mv.branch_id, br.name,
                          mv.warehouse_id, w.code, w.name, w.cold_room
                having sum(mv.qty_change) <> 0
                 order by m.name, b.expiry_date, b.batch_no, w.name nulls first, mv.batch_id
                offset :offset limit :limit""", p,
                (rs, n) -> new Row(rs.getObject("batch_id", UUID.class), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getObject("warehouse_id", UUID.class),
                        rs.getString("warehouse_code"), rs.getString("warehouse_name"), rs.getBoolean("cold_room"),
                        rs.getBigDecimal("qty")));
    }

    public long count(Filter f) {
        Long n = jdbc.queryForObject("""
                select count(*) from (select 1 """ + FROM + where(f) + """

                 group by mv.batch_id, mv.warehouse_id having sum(mv.qty_change) <> 0) x""", params(f), Long.class);
        return n == null ? 0 : n;
    }

    /** Per location over the same filter but ignoring the warehouse part, so every tab can show its total. */
    public List<LocationTotal> totals(Filter f) {
        Filter all = new Filter(f.tenantId(), f.branchId(), null, false, f.search());
        return jdbc.query("""
                select x.warehouse_id, w.code, w.name, sum(x.qty) as qty, count(*) as batches
                  from (select mv.batch_id, mv.warehouse_id, sum(mv.qty_change) as qty """ + FROM + where(all) + """

                         group by mv.batch_id, mv.warehouse_id having sum(mv.qty_change) <> 0) x
                  left join warehouse w on w.tenant_id = :tenantId and w.id = x.warehouse_id
                 group by x.warehouse_id, w.code, w.name
                 order by w.name nulls first""", params(all),
                (rs, n) -> new LocationTotal(rs.getObject("warehouse_id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getBigDecimal("qty"), rs.getLong("batches")));
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Integer n = jdbc.queryForObject("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId), Integer.class);
        return n != null && n > 0;
    }

    public Optional<BatchInfo> batch(UUID tenantId, UUID batchId) {
        return jdbc.query("select id, branch_id, batch_no from batch where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", batchId),
                (rs, n) -> new BatchInfo(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("batch_no"))).stream().findFirst();
    }

    public Optional<WarehouseInfo> warehouse(UUID tenantId, UUID id) {
        return jdbc.query("""
                select id, branch_id, name, is_active from warehouse where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, n) -> new WarehouseInfo(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("name"), rs.getBoolean("is_active"))).stream().findFirst();
    }

    /** Gives the batch a balance row (0 on hand) if it has none, then locks it FOR UPDATE: moves of one batch queue up. */
    public void lockBatch(UUID tenantId, UUID batchId, UUID userId, Instant now) {
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at,
                                           updated_by)
                select b.id, b.tenant_id, b.branch_id, 0, :now, :userId, :now, :userId
                  from batch b where b.tenant_id = :tenantId and b.id = :batchId
                on conflict (batch_id) do nothing""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("batchId", batchId)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
        jdbc.queryForObject("select qty from stock_balance where tenant_id = :tenantId and batch_id = :batchId for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("batchId", batchId), BigDecimal.class);
    }

    /** What the location holds of the batch right now (null warehouse = not assigned). Call after {@link #lockBatch}. */
    public BigDecimal onHand(UUID tenantId, UUID batchId, UUID warehouseId) {
        BigDecimal qty = jdbc.queryForObject("""
                select coalesce(sum(qty_change), 0) from inventory_movement
                 where tenant_id = :tenantId and batch_id = :batchId and warehouse_id is not distinct from :warehouseId""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("batchId", batchId)
                        .addValue("warehouseId", warehouseId), BigDecimal.class);
        return qty == null ? BigDecimal.ZERO : qty;
    }

    public Optional<Move> findByKey(UUID tenantId, UUID userId, String key) {
        return jdbc.query(MOVE_SELECT + " and created_by = :userId and idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("userId", userId).addValue("key", key),
                MOVE).stream().findFirst();
    }

    public Optional<Move> findMove(UUID tenantId, UUID id) {
        return jdbc.query(MOVE_SELECT + " and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), MOVE).stream().findFirst();
    }

    /** Serialises two requests carrying one key until the first commits, so the second sees its document. */
    public void lockKey(UUID tenantId, UUID userId, String key) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(:k, 0))::text",
                new MapSqlParameterSource("k", tenantId + ":" + userId + ":" + key), String.class);
    }

    public UUID insertMove(UUID tenantId, UUID branchId, UUID batchId, UUID from, UUID to, BigDecimal qty, String note,
            String key, String hash, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into stock_location_move (id, tenant_id, branch_id, batch_id, from_warehouse_id, to_warehouse_id,
                       qty, note, idempotency_key, request_hash, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :batchId, :from, :to, :qty, :note, :key, :hash, :now, :userId, :now,
                        :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("batchId", batchId).addValue("from", from).addValue("to", to).addValue("qty", qty)
                        .addValue("note", note).addValue("key", key).addValue("hash", hash)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
        return id;
    }

    /** One ledger row of a move: TRANSFER_OUT (negative) at the source, TRANSFER_IN (positive) at the target. */
    public void insertMovement(UUID tenantId, UUID branchId, UUID batchId, UUID warehouseId, BigDecimal qtyChange,
            String movementType, String sourceType, UUID sourceId, UUID userId, Instant now) {
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, warehouse_id, qty_change,
                       movement_type, source_type, source_id, occurred_at, created_at, created_by)
                values (:id, :tenantId, :branchId, :batchId, :warehouseId, :qty, :type, :sourceType, :sourceId, :now,
                        :now, :userId)""",
                new MapSqlParameterSource("id", Uuids.v7()).addValue("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("batchId", batchId)
                        .addValue("warehouseId", warehouseId).addValue("qty", qtyChange)
                        .addValue("type", movementType).addValue("sourceType", sourceType)
                        .addValue("sourceId", sourceId).addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }

    private static final String MOVE_SELECT = """
            select id, branch_id, batch_id, from_warehouse_id, to_warehouse_id, qty, note, request_hash, created_at,
                   version
              from stock_location_move where tenant_id = :tenantId""";

    private static final org.springframework.jdbc.core.RowMapper<Move> MOVE = (rs, n) -> new Move(
            rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getObject("batch_id", UUID.class),
            rs.getObject("from_warehouse_id", UUID.class), rs.getObject("to_warehouse_id", UUID.class),
            rs.getBigDecimal("qty"), rs.getString("note"), rs.getString("request_hash"),
            rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));

    private static String where(Filter f) {
        StringBuilder sql = new StringBuilder();
        if (f.branchId() != null) {
            sql.append(" and mv.branch_id = :branchId");
        }
        if (f.warehouseId() != null) {
            sql.append(" and mv.warehouse_id = :warehouseId");
        } else if (f.unassigned()) {
            sql.append(" and mv.warehouse_id is null");
        }
        if (f.search() != null) {
            sql.append(" and (lower(m.name) like :pattern escape '\\' or lower(m.code) like :pattern escape '\\'"
                    + " or lower(b.batch_no) like :pattern escape '\\')");
        }
        return sql.toString();
    }

    private static MapSqlParameterSource params(Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", f.tenantId());
        if (f.branchId() != null) {
            p.addValue("branchId", f.branchId());
        }
        if (f.warehouseId() != null) {
            p.addValue("warehouseId", f.warehouseId());
        }
        if (f.search() != null) {
            p.addValue("pattern", "%" + f.search().toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                    .replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return p;
    }
}
