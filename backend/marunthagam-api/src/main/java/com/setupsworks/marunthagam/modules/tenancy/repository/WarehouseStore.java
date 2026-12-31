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

/** Warehouses of a branch (MKT-06, CAT-27). Plain JDBC under the caller's RLS. */
@Repository
public class WarehouseStore {

    public record Values(UUID branchId, String code, String name, boolean coldRoom, boolean active) {
    }

    public record Row(UUID id, Values values, String branchName, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select w.id, w.branch_id, b.name as branch_name, w.code, w.name, w.cold_room, w.is_active, w.updated_at,
                   w.version
              from warehouse w join branch b on b.id = w.branch_id and b.tenant_id = w.tenant_id
             where w.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getObject("branch_id", UUID.class), rs.getString("code"), rs.getString("name"),
                    rs.getBoolean("cold_room"), rs.getBoolean("is_active")),
            rs.getString("branch_name"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    WarehouseStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Row> list(UUID tenantId, UUID branchId, Boolean active) {
        return jdbc.query(SELECT + (branchId == null ? "" : " and w.branch_id = :branchId")
                + (active == null ? "" : " and w.is_active = :active") + " order by lower(b.name), lower(w.name), w.id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("active", active), ROW);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update" can't lock the joined branch row, so it names the table to lock.
        return jdbc.query(SELECT + " and w.id = :id" + (forUpdate ? " for update of w" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Boolean found = jdbc.queryForObject("select exists (select 1 from branch where tenant_id = :tenantId and id = :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", branchId), Boolean.class);
        return Boolean.TRUE.equals(found);
    }

    public boolean nameTaken(UUID tenantId, UUID branchId, String name, UUID exceptId) {
        return exists("lower(name) = lower(:name)", tenantId, branchId, name, null, exceptId);
    }

    public boolean codeTaken(UUID tenantId, UUID branchId, String code, UUID exceptId) {
        return exists("code = :code", tenantId, branchId, null, code, exceptId);
    }

    private boolean exists(String test, UUID tenantId, UUID branchId, String name, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("select exists (select 1 from warehouse where tenant_id = :tenantId"
                + " and branch_id = :branchId and " + test + " and id <> :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId).addValue("name", name)
                        .addValue("code", code).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into warehouse (id, tenant_id, branch_id, code, name, cold_room, is_active, created_at,
                                       created_by, updated_at, updated_by)
                values (:id, :tenantId, :branchId, :code, :name, :coldRoom, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now));
        return id;
    }

    /** The branch of a warehouse never changes, so it is not in the update. */
    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update warehouse set code = :code, name = :name, cold_room = :coldRoom, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("branchId", v.branchId())
                .addValue("code", v.code()).addValue("name", v.name()).addValue("coldRoom", v.coldRoom())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }
}
