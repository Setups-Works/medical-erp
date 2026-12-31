package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Default receiving / issuing warehouse of each branch (MKT-06). Plain JDBC under the caller's RLS. */
@Repository
public class WarehouseSettingStore {

    /** A branch with its defaults; version 0 and null ids when the branch has no row yet. */
    public record Row(UUID branchId, String branchName, String branchCode, int activeWarehouses, UUID defaultInId,
            UUID defaultOutId, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select b.id as branch_id, b.name, b.code,
                   (select count(*) from warehouse w where w.tenant_id = b.tenant_id and w.branch_id = b.id
                       and w.is_active) as active_warehouses,
                   s.default_in_warehouse_id, s.default_out_warehouse_id, s.updated_at, coalesce(s.version, 0) as version
              from branch b
              left join branch_warehouse_setting s on s.tenant_id = b.tenant_id and s.branch_id = b.id
             where b.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> {
        Timestamp updated = rs.getTimestamp("updated_at");
        return new Row(rs.getObject("branch_id", UUID.class), rs.getString("name"), rs.getString("code"),
                rs.getInt("active_warehouses"), rs.getObject("default_in_warehouse_id", UUID.class),
                rs.getObject("default_out_warehouse_id", UUID.class), updated == null ? null : updated.toInstant(),
                rs.getLong("version"));
    };

    private final NamedParameterJdbcTemplate jdbc;

    WarehouseSettingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> list(UUID tenantId) {
        return jdbc.query(SELECT + " order by b.is_head_office desc, lower(b.name), b.id",
                new MapSqlParameterSource("tenantId", tenantId), ROW);
    }

    /** One branch's row; locks the setting row (when there is one) so two saves can't both pass the version check. */
    public Optional<Row> find(UUID tenantId, UUID branchId, boolean forUpdate) {
        return jdbc.query(SELECT + " and b.id = :branchId" + (forUpdate ? " for update of b" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId), ROW).stream()
                .findFirst();
    }

    /** True when the warehouse is active and belongs to this branch. */
    public boolean usableWarehouse(UUID tenantId, UUID branchId, UUID warehouseId) {
        Boolean ok = jdbc.queryForObject("""
                select exists (select 1 from warehouse where tenant_id = :tenantId and branch_id = :branchId
                                  and id = :id and is_active)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("id", warehouseId), Boolean.class);
        return Boolean.TRUE.equals(ok);
    }

    /** True when a branch uses this warehouse as its default receiving or issuing warehouse. */
    public boolean isBranchDefault(UUID tenantId, UUID warehouseId) {
        Boolean used = jdbc.queryForObject("""
                select exists (select 1 from branch_warehouse_setting where tenant_id = :tenantId
                                  and (default_in_warehouse_id = :id or default_out_warehouse_id = :id))""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", warehouseId), Boolean.class);
        return Boolean.TRUE.equals(used);
    }

    public void insert(UUID tenantId, UUID branchId, UUID inId, UUID outId, UUID userId, Instant now) {
        jdbc.update("""
                insert into branch_warehouse_setting (id, tenant_id, branch_id, default_in_warehouse_id,
                       default_out_warehouse_id, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :inId, :outId, :now, :userId, :now, :userId)""",
                params(tenantId, branchId, inId, outId, userId, now).addValue("id", Uuids.v7()));
    }

    public void update(UUID tenantId, UUID branchId, UUID inId, UUID outId, UUID userId, Instant now) {
        jdbc.update("""
                update branch_warehouse_setting set default_in_warehouse_id = :inId, default_out_warehouse_id = :outId,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and branch_id = :branchId""",
                params(tenantId, branchId, inId, outId, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID branchId, UUID inId, UUID outId, UUID userId,
            Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("inId", inId)
                .addValue("outId", outId).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }
}
