package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads and writes for the opening stock import: a batch, its balance and one OPENING movement (the ledger). */
@Repository
public class OpeningStockStore {

    private final NamedParameterJdbcTemplate jdbc;

    OpeningStockStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UUID itemByCode(UUID tenantId, String code) {
        return one("select id from item where tenant_id = :tenantId and lower(code) = :code and is_active",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code.toLowerCase(java.util.Locale.ROOT)));
    }

    /** The medicine's pack and loose units; either may be null. */
    public record Units(UUID packUnitId, UUID looseUnitId) {
    }

    public Units units(UUID tenantId, UUID itemId) {
        return jdbc.queryForObject("select pack_unit_id, loose_unit_id from item where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", itemId),
                (rs, n) -> new Units(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)));
    }

    public UUID branchByCode(UUID tenantId, String code) {
        return one("select id from branch where tenant_id = :tenantId and upper(code) = :code and is_active",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code.toUpperCase(java.util.Locale.ROOT)));
    }

    /** The only branch when there is exactly one, else null. */
    public UUID onlyBranch(UUID tenantId) {
        List<UUID> ids = jdbc.queryForList("select id from branch where tenant_id = :tenantId and is_active limit 2",
                new MapSqlParameterSource("tenantId", tenantId), UUID.class);
        return ids.size() == 1 ? ids.get(0) : null;
    }

    public boolean batchExists(UUID tenantId, UUID branchId, UUID itemId, String batchNo, LocalDate expiry,
            BigDecimal mrp) {
        Integer n = jdbc.queryForObject("""
                select count(*) from batch where tenant_id = :tenantId and branch_id = :branchId and item_id = :itemId
                   and batch_no = :batchNo and expiry_date = :expiry and mrp = :mrp""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("itemId", itemId).addValue("batchNo", batchNo).addValue("expiry", Date.valueOf(expiry))
                        .addValue("mrp", mrp), Integer.class);
        return n != null && n > 0;
    }

    /** Creates the batch, its balance and the OPENING movement in the caller's transaction; returns the batch id. */
    public UUID insertOpening(UUID tenantId, UUID branchId, UUID itemId, String batchNo, LocalDate expiry,
            BigDecimal mrp, BigDecimal purchaseRate, BigDecimal landedCost, BigDecimal qty, UUID userId, Instant now) {
        UUID batchId = Uuids.v7();
        Timestamp at = Timestamp.from(now);
        jdbc.update("""
                insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, purchase_rate,
                                   landed_cost, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :itemId, :batchNo, :expiry, :mrp, :rate, :landed, :now, :by, :now,
                        :by)""",
                new MapSqlParameterSource("id", batchId).addValue("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("itemId", itemId).addValue("batchNo", batchNo).addValue("expiry", Date.valueOf(expiry))
                        .addValue("mrp", mrp).addValue("rate", purchaseRate, Types.NUMERIC)
                        .addValue("landed", landedCost, Types.NUMERIC)
                        .addValue("now", at).addValue("by", userId, Types.OTHER));
        jdbc.update("""
                insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at,
                                           updated_by)
                values (:id, :tenantId, :branchId, :qty, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", batchId).addValue("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("qty", qty).addValue("now", at).addValue("by", userId, Types.OTHER));
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                       source_type, source_id, occurred_at, created_at, created_by)
                values (:mid, :tenantId, :branchId, :id, :qty, 'OPENING', 'OPENING_IMPORT', :id, :now, :now, :by)""",
                new MapSqlParameterSource("mid", Uuids.v7()).addValue("id", batchId).addValue("tenantId", tenantId)
                        .addValue("branchId", branchId).addValue("qty", qty).addValue("now", at)
                        .addValue("by", userId, Types.OTHER));
        return batchId;
    }

    private UUID one(String sql, MapSqlParameterSource p) {
        List<UUID> ids = jdbc.queryForList(sql, p, UUID.class);
        return ids.isEmpty() ? null : ids.get(0);
    }
}
