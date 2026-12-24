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
 * Units (CAT-17): what stock is counted and sold in. Plain JDBC under the caller's RLS tenant, filtering on
 * {@code tenant_id} as well.
 */
@Repository
public class UnitStore {

    /** What a unit holds; the code is already upper-case and the name tidied by the service. */
    public record Values(String code, String name, boolean allowsDecimal, boolean active) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    private static final String SELECT = "select id, code, name, allows_decimal, is_active, updated_at, version "
            + "from unit where tenant_id = :tenantId";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("code"), rs.getString("name"), rs.getBoolean("allows_decimal"),
                    rs.getBoolean("is_active")),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    UnitStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Codes or names containing {@code q} (case-insensitive), those starting with it first, then by name. */
    public Page page(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("active", active)
                .addValue("q", q == null ? null : like(q, false)).addValue("starts", q == null ? null : like(q, true))
                .addValue("offset", offset).addValue("limit", limit);
        String where = (q == null ? "" : " and (lower(code) like :q escape '\\' or lower(name) like :q escape '\\')")
                + (active == null ? "" : " and is_active = :active");
        Long total = jdbc.queryForObject("select count(*) from unit where tenant_id = :tenantId" + where, p,
                Long.class);
        String order = q == null ? " order by lower(name), id"
                : " order by (lower(code) like :starts escape '\\' or lower(name) like :starts escape '\\') desc,"
                        + " lower(name), id";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(UUID tenantId, String code, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from unit where tenant_id = :tenantId and code = :code and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The same normalisation as {@code ux_unit_tenant_name}: case and runs of spaces ignored. */
    public boolean nameTaken(UUID tenantId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from unit where tenant_id = :tenantId
                                  and lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:name)
                                  and id <> :id)""", new MapSqlParameterSource("tenantId", tenantId)
                .addValue("name", name).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId), Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The unit whose name (case and spacing ignored) or code is this text; a name match and an active one first. */
    public Optional<Row> byNameOrCode(UUID tenantId, String text) {
        return jdbc.query(SELECT + " and (lower(regexp_replace(btrim(name), '\\s+', ' ', 'g')) = lower(:text)"
                + " or code = upper(:text)) order by is_active desc, (code = upper(:text)), id limit 1",
                new MapSqlParameterSource("tenantId", tenantId).addValue("text", text), ROW).stream().findFirst();
    }

    /** Adds the unit; empty when its name or code is already there. */
    public Optional<UUID> insertIfNew(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int rows = jdbc.update("""
                insert into unit (id, tenant_id, code, name, allows_decimal, is_active, created_at, created_by,
                                  updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :allowsDecimal, :active, :now, :userId, :now, :userId)
                on conflict do nothing""", params(tenantId, id, v, userId, now));
        return rows == 1 ? Optional.of(id) : Optional.empty();
    }

    public UUID insert(UUID tenantId, Values v, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into unit (id, tenant_id, code, name, allows_decimal, is_active, created_at, created_by,
                                  updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :allowsDecimal, :active, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now));
        return id;
    }

    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update unit set code = :code, name = :name, allows_decimal = :allowsDecimal, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", v.code())
                .addValue("name", v.name()).addValue("allowsDecimal", v.allowsDecimal())
                .addValue("active", v.active()).addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
