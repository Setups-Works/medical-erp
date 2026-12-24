package com.setupsworks.marunthagam.modules.catalog.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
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
 * Medicine categories and therapeutic classes (CAT-06): a two-level tree per kind, one table. Plain JDBC; runs under
 * the caller's RLS tenant and filters on {@code tenant_id} as well.
 */
@Repository
public class CategoryStore {

    public record Row(UUID id, String kind, UUID parentId, String parentName, String name, boolean active,
            BigDecimal maxDiscountPct, Instant updatedAt, long version) {
    }

    private static final String SELECT = """
            select c.id, c.kind, c.parent_id, p.name as parent_name, c.name, c.is_active, c.max_discount_pct,
                   c.updated_at, c.version
              from item_category c left join item_category p on p.id = c.parent_id and p.tenant_id = c.tenant_id
             where c.tenant_id = :tenantId""";

    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("kind"),
            rs.getObject("parent_id", UUID.class), rs.getString("parent_name"), rs.getString("name"),
            rs.getBoolean("is_active"), rs.getBigDecimal("max_discount_pct"),
            rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));

    private final NamedParameterJdbcTemplate jdbc;

    CategoryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Top level first, children under their parent, each by name. {@code kind} null = both kinds. */
    public List<Row> list(UUID tenantId, String kind, Boolean active) {
        return jdbc.query(SELECT + (kind == null ? "" : " and c.kind = :kind")
                + (active == null ? "" : " and c.is_active = :active")
                + " order by c.kind, lower(coalesce(p.name, c.name)), (c.parent_id is not null), lower(c.name), c.id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind).addValue("active", active),
                ROW);
    }

    /** {@code forUpdate} locks the row until the transaction ends (the update compares versions under it). */
    public Optional<Row> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " and c.id = :id" + (forUpdate ? " for update of c" : ""),
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), ROW).stream().findFirst();
    }

    /** True when the same name (ignoring case) already sits under the same parent (or among the top level). */
    public boolean nameTaken(UUID tenantId, String kind, UUID parentId, String name, UUID exceptId) {
        Boolean taken = jdbc.queryForObject("""
                select exists (select 1 from item_category where tenant_id = :tenantId and kind = :kind
                                  and parent_id is not distinct from :parentId and lower(name) = lower(:name)
                                  and id <> :id)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind).addValue("parentId", parentId)
                        .addValue("name", name).addValue("id", exceptId == null ? new UUID(0, 0) : exceptId),
                Boolean.class);
        return Boolean.TRUE.equals(taken);
    }

    /** The group with this name at either level (ignoring case), an active and top-level one first. */
    public Optional<Row> byName(UUID tenantId, String kind, String name) {
        return jdbc.query(SELECT + " and c.kind = :kind and lower(c.name) = lower(:name)"
                + " order by c.is_active desc, (c.parent_id is not null), c.id limit 1",
                new MapSqlParameterSource("tenantId", tenantId).addValue("kind", kind).addValue("name", name), ROW)
                .stream().findFirst();
    }

    /** Adds a top-level group; empty when the name is already there (also when another save adds it at once). */
    public Optional<UUID> insertIfNew(UUID tenantId, String kind, String name, UUID userId, Instant now) {
        UUID id = Uuids.v7();
        int rows = jdbc.update("""
                insert into item_category (id, tenant_id, kind, name, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :kind, :name, :now, :userId, :now, :userId)
                on conflict do nothing""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("kind", kind)
                        .addValue("name", name).addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return rows == 1 ? Optional.of(id) : Optional.empty();
    }

    public boolean hasActiveChildren(UUID tenantId, UUID id) {
        Boolean has = jdbc.queryForObject("""
                select exists (select 1 from item_category where tenant_id = :tenantId and parent_id = :id
                                  and is_active)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), Boolean.class);
        return Boolean.TRUE.equals(has);
    }

    public UUID insert(UUID tenantId, String kind, UUID parentId, String name, BigDecimal maxDiscountPct,
            UUID userId, Instant now) {
        UUID id = Uuids.v7();
        jdbc.update("""
                insert into item_category (id, tenant_id, kind, parent_id, name, max_discount_pct, created_at,
                                           created_by, updated_at, updated_by)
                values (:id, :tenantId, :kind, :parentId, :name, :maxDiscountPct, :now, :userId, :now, :userId)""",
                new MapSqlParameterSource("id", id).addValue("tenantId", tenantId).addValue("kind", kind)
                        .addValue("parentId", parentId).addValue("name", name)
                        .addValue("maxDiscountPct", maxDiscountPct, Types.NUMERIC)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
        return id;
    }

    public void update(UUID tenantId, UUID id, String name, boolean active, BigDecimal maxDiscountPct, UUID userId,
            Instant now) {
        jdbc.update("""
                update item_category set name = :name, is_active = :active, max_discount_pct = :maxDiscountPct,
                       updated_at = :now, updated_by = :userId, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id).addValue("name", name)
                        .addValue("active", active).addValue("maxDiscountPct", maxDiscountPct, Types.NUMERIC)
                        .addValue("now", Timestamp.from(now))
                        .addValue("userId", userId));
    }
}
