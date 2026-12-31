package com.setupsworks.marunthagam.modules.inventory.repository;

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
 * Batch categories (IJX-03). Plain JDBC under the caller's RLS tenant, filtering on {@code tenant_id} as well. The
 * code is already upper-case and the text tidied by the service.
 */
@Repository
public class BatchCategoryStore {

    /** What a category holds. */
    public record Values(String code, String name, String description, boolean active) {
    }

    public record Row(UUID id, Values values, Instant updatedAt, long version) {
    }

    public record Page(List<Row> rows, long total) {
    }

    /** How many categories match the search, active and inactive (the status filter does not apply to these). */
    public record Counts(long active, long inactive) {
    }

    private static final String SELECT = "select id, code, name, description, is_active, updated_at, version "
            + "from batch_category where tenant_id = :tenantId";

    private static final String NAME_KEY = "lower(regexp_replace(name, '\\s', '', 'g'))";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class),
            new Values(rs.getString("code"), rs.getString("name"), rs.getString("description"),
                    rs.getBoolean("is_active")),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    BatchCategoryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Codes or names containing {@code q} (case-insensitive), those starting with it first, then by name. */
    public Page page(UUID tenantId, String q, Boolean active, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        String where = search(p, q);
        if (active != null) {
            where += " and is_active = :active";
            p.addValue("active", active);
        }
        Long total = jdbc.queryForObject("select count(*) from batch_category where tenant_id = :tenantId" + where, p,
                Long.class);
        String order = q == null ? " order by lower(name), code, id"
                : " order by (lower(code) like :starts escape '\\' or lower(name) like :starts escape '\\') desc,"
                        + " lower(name), code, id";
        return new Page(jdbc.query(SELECT + where + order + " offset :offset limit :limit", p, ROW),
                total == null ? 0 : total);
    }

    public Counts counts(UUID tenantId, String q) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        String where = search(p, q);
        return jdbc.queryForObject("""
                select count(*) filter (where is_active) as active, count(*) filter (where not is_active) as inactive
                  from batch_category where tenant_id = :tenantId""" + where, p,
                (rs, n) -> new Counts(rs.getLong("active"), rs.getLong("inactive")));
    }

    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and id = :id" + (forUpdate ? " for update" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    public Optional<Row> findByIdempotencyKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and idempotency_key = :key",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", key), ROW).stream().findFirst();
    }

    /** Codes are stored upper-case, so an equal upper-case code is the same code in any case. */
    public boolean codeTaken(UUID tenantId, String code) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from batch_category where tenant_id = :tenantId and code = :code)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("code", code), Boolean.class));
    }

    /** The same rule as {@code ux_batch_category_name}: ignoring case and spaces. */
    public boolean nameTaken(UUID tenantId, String nameKey, UUID exceptId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from batch_category where tenant_id = "
                + ":tenantId and " + NAME_KEY + " = :key and id <> :id)",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", nameKey)
                        .addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class));
    }

    public UUID insert(UUID tenantId, Values v, UUID idempotencyKey, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into batch_category (id, tenant_id, code, name, description, is_active, idempotency_key,
                                            created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :code, :name, :description, :active, :key, :now, :userId, :now, :userId)""",
                params(tenantId, id, v, userId, now).addValue("key", idempotencyKey));
        return id;
    }

    /** The code is not in the update: it cannot change after the category is created. */
    public void update(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        jdbc.update("""
                update batch_category set name = :name, description = :description, is_active = :active,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""", params(tenantId, id, v, userId, now));
    }

    private static String search(MapSqlParameterSource p, String q) {
        if (q == null) {
            return "";
        }
        p.addValue("q", like(q, false)).addValue("starts", like(q, true));
        return " and (lower(code) like :q escape '\\' or lower(name) like :q escape '\\')";
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID id, Values v, UUID userId, Instant now) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("code", v.code())
                .addValue("name", v.name()).addValue("description", v.description()).addValue("active", v.active())
                .addValue("now", Timestamp.from(now)).addValue("userId", userId);
    }

    /** A LIKE pattern for the text with %, _ and \ taken literally. */
    private static String like(String q, boolean startsWith) {
        String escaped = q.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return (startsWith ? "" : "%") + escaped + "%";
    }
}
