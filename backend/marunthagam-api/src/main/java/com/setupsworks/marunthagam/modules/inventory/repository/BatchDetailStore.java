package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * One batch, the same batch in other branches, its ledger rows and its block status (INV-20). "The same batch" is the
 * medicine, batch number and expiry date. Plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 */
@Repository
public class BatchDetailStore {

    public record Batch(UUID id, UUID itemId, String itemCode, String itemName, UUID branchId, String branchName,
            String batchNo, LocalDate mfgDate, LocalDate expiryDate, BigDecimal mrp, BigDecimal ptr,
            BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty, String status, String blockReason,
            long version, UUID categoryId, String categoryCode, String categoryName) {
    }

    public record Movement(UUID id, Instant occurredAt, String movementType, BigDecimal qtyChange, String sourceType,
            String sourceNo) {
    }

    private static final String SELECT = """
            select b.id, b.item_id, i.code as item_code, i.name as item_name, b.branch_id, br.name as branch_name,
                   b.batch_no, b.mfg_date, b.expiry_date, b.mrp, b.ptr, b.purchase_rate, b.landed_cost,
                   coalesce(s.qty, 0) as qty, b.status, b.block_reason, b.version,
                   b.batch_category_id, c.code as category_code, c.name as category_name
              from batch b
              left join batch_category c on c.tenant_id = b.tenant_id and c.id = b.batch_category_id
              join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
              join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
              left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
             where b.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    BatchDetailStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Batch> find(UUID tenantId, UUID id) {
        return query(SELECT + " and b.id = :id", tenant(tenantId).addValue("id", id)).stream().findFirst();
    }

    /** Every row of the same batch (all branches and MRPs), the given one included. */
    public List<Batch> sameBatch(UUID tenantId, Batch batch) {
        return query(SELECT + " and b.item_id = :itemId and b.batch_no = :batchNo and b.expiry_date = :expiry"
                + " order by br.name, b.mrp, b.id", same(tenantId, batch));
    }

    /** Locks those rows, in id order so two people changing the same batch can't deadlock. */
    public void lockSameBatch(UUID tenantId, Batch batch) {
        jdbc.queryForList("""
                select id from batch
                 where tenant_id = :tenantId and item_id = :itemId and batch_no = :batchNo and expiry_date = :expiry
                 order by id for update""", same(tenantId, batch), UUID.class);
    }

    public void setStatus(UUID tenantId, UUID id, String status, String reason, UUID userId, Instant now) {
        jdbc.update("""
                update batch set status = :status, block_reason = :reason, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("status", status).addValue("reason", reason)
                        .addValue("userId", userId).addValue("now", Timestamp.from(now)));
    }

    public void setCategory(UUID tenantId, UUID id, UUID categoryId, UUID userId, Instant now) {
        jdbc.update("""
                update batch set batch_category_id = :categoryId, updated_at = :now, updated_by = :userId,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                tenant(tenantId).addValue("id", id).addValue("categoryId", categoryId).addValue("userId", userId)
                        .addValue("now", Timestamp.from(now)));
    }

    /** Locks one batch row so two people changing its category cannot both win. */
    public void lock(UUID tenantId, UUID id) {
        jdbc.queryForList("select id from batch where tenant_id = :tenantId and id = :id for update",
                tenant(tenantId).addValue("id", id), UUID.class);
    }

    public long countMovements(UUID tenantId, UUID batchId) {
        Long n = jdbc.queryForObject(
                "select count(*) from inventory_movement where tenant_id = :tenantId and batch_id = :batchId",
                tenant(tenantId).addValue("batchId", batchId), Long.class);
        return n == null ? 0 : n;
    }

    /** Latest first. The document number is known for stock adjustments, the only writer so far. */
    public List<Movement> movements(UUID tenantId, UUID batchId, int offset, int limit) {
        return jdbc.query("""
                select mv.id, mv.occurred_at, mv.movement_type, mv.qty_change, mv.source_type, a.doc_no as source_no
                  from inventory_movement mv
                  left join stock_adjustment a on mv.source_type = 'STOCK_ADJUSTMENT' and a.tenant_id = mv.tenant_id
                       and a.id = mv.source_id
                 where mv.tenant_id = :tenantId and mv.batch_id = :batchId
                 order by mv.occurred_at desc, mv.id desc offset :offset limit :limit""",
                tenant(tenantId).addValue("batchId", batchId).addValue("offset", offset).addValue("limit", limit),
                (rs, n) -> new Movement(rs.getObject("id", UUID.class), rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("movement_type"), rs.getBigDecimal("qty_change"), rs.getString("source_type"),
                        rs.getString("source_no")));
    }

    private List<Batch> query(String sql, MapSqlParameterSource p) {
        return jdbc.query(sql, p, (rs, n) -> new Batch(rs.getObject("id", UUID.class),
                rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("batch_no"),
                rs.getObject("mfg_date", LocalDate.class), rs.getObject("expiry_date", LocalDate.class),
                rs.getBigDecimal("mrp"), rs.getBigDecimal("ptr"), rs.getBigDecimal("purchase_rate"),
                rs.getBigDecimal("landed_cost"), rs.getBigDecimal("qty"), rs.getString("status"),
                rs.getString("block_reason"), rs.getLong("version"), rs.getObject("batch_category_id", UUID.class),
                rs.getString("category_code"), rs.getString("category_name")));
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static MapSqlParameterSource same(UUID tenantId, Batch b) {
        return tenant(tenantId).addValue("itemId", b.itemId()).addValue("batchNo", b.batchNo())
                .addValue("expiry", b.expiryDate());
    }
}
