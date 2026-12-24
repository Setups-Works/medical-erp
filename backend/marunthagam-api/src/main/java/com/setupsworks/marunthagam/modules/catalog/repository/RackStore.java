package com.setupsworks.marunthagam.modules.catalog.repository;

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

/**
 * Racks (CAT-07): shelf / bin locations of a branch. Plain JDBC under the caller's RLS tenant, filtering on
 * {@code tenant_id} as well. The {@code branch} table is read directly (name, existence), as inventory does.
 */
@Repository
public class RackStore {

    /** What a rack holds; the code is already upper-case and text tidied by the service. */
    public record Values(String code, String name, String note, boolean active) {
    }

    public record Row(UUID id, UUID branchId, String branchName, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String FROM = " from rack r join branch b on b.tenant_id = r.tenant_id and b.id = r.branch_id"
            + " where r.tenant_id = :tenantId";

    private static final String SELECT = "select r.id, r.branch_id, b.name as branch_name, r.code, r.name, "
            + "r.shelf_note, r.is_active, r.updated_at, r.version" + FROM;

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
            new Values(rs.getString("code"), rs.getString("name"), rs.getString("shelf_note"),
                    rs.getBoolean("is_active")),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    RackStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        Integer n = jdbc.queryForObject("select count(*) from branch where tenant_id = :tenantId and id = :branchId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId), Integer.class);
        return n != null && n > 0;
    }

    /** Codes or names containing {@code q} (case-insensitive), those starting with it first, then by branch and code. */
    public Page page(UUID tenantId, UUID branchId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        String where = "";
        if (branchId != null) {
            where += " and r.branch_id = :branchId";
            p.addValue("branchId", branchId);
        }
        if (q != null) {
            where += " and (lower(r.code) like :q escape '\\' or lower(r.name) like :q escape '\\')";
            p.addValue("q", like(q, false)).addValue("starts", like(q, true));
        }
        if (active != null) {
            where += " and r.is_active = :active";
            p.addValue("active", active);
        }
        Long total = jdbc.queryForObject("select count(*)" + FROM + where, p, Long.class);
        String order = q == null ? " order by lower(b.name), r.code, r.id"
                : " order by (lower(r.code) like :starts escape '\\' or lower(r.name) like :starts escape '\\') desc,"
                        + " lower(b.name), r.code, r.id";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        // "for update of r": the lock goes on the rack only, not on the branch row joined for its name.
        return jdbc.query(SELECT + " and r.id = :id" + (forUpdate ? " for update of r" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(UUID tenantId, UUID branchId, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from rack where tenant_id = :tenantId and branch_id = :branchId
                                  and code = :code and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("code", code).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    public UUID insert(UUID tenantId, UUID branchId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into rack (id, tenant_id, branch_id, code, name, shelf_note, is_active, created_at, created_by,
                                  updated_at, updated_by)
                values (:id, :tenantId, :branchId, :code, :name, :note, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now).addValue("branchId", branchId));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update rack set code = :code, name = :name, shelf_note = :note, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", v.code())
                .addValue("name", v.name()).addValue("note", v.note()).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
